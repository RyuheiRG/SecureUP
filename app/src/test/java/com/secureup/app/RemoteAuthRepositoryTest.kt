package com.secureup.app

import com.secureup.app.data.crypto.CryptoManager
import com.secureup.app.data.crypto.KdfParams
import com.secureup.app.data.remote.SaltDto
import com.secureup.app.data.repository.RemoteAuthRepository
import com.secureup.app.data.repository.SessionManager
import com.secureup.app.domain.repository.AuthError
import com.secureup.app.domain.repository.AuthResult
import java.io.IOException
import java.util.Base64
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Contrato del registro y login reales. El KDF paga una sola iteración para
 * que la suite no tarde 600 000 por caso; en producción queda el mínimo real.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RemoteAuthRepositoryTest {

    private val dispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(dispatcher)

    private val api = FakeSecureUpApi()
    private val sessionManager = SessionManager()
    private val cryptoManager = CryptoManager(minIterations = 1)
    private var nowMillis = 1_000L

    private val repository = RemoteAuthRepository(
        api = api,
        cryptoManager = cryptoManager,
        sessionManager = sessionManager,
        ioDispatcher = dispatcher,
        nowMillis = { nowMillis },
    )

    @Test
    fun register_derivesKeysAndSendsContractFields() = runTest(dispatcher) {
        val result = repository.register("  ana@example.com  ", PASSWORD)

        assertTrue(result is AuthResult.Success)
        assertEquals(listOf("ana@example.com"), api.saltRequests)

        val request = api.registerRequests.single()
        assertEquals("ana@example.com", request.email)
        assertEquals(1, request.kdfVersion)
        assertEquals(1, request.kdfIterations)

        val salt = Base64.getDecoder().decode(request.kdfSalt)
        val authHash = Base64.getDecoder().decode(request.authHash)
        assertEquals(CryptoManager.SALT_SIZE, salt.size)
        assertEquals(CryptoManager.KEY_SIZE_BITS / 8, authHash.size)

        val expected = cryptoManager.deriveKeys(
            masterPassword = PASSWORD.toCharArray(),
            salt = salt,
            params = KdfParams(version = 1, iterations = 1),
        )
        assertEquals(Base64.getEncoder().encodeToString(expected.authHash), request.authHash)
        expected.authHash.fill(0)

        val session = (result as AuthResult.Success).session
        assertEquals("ana@example.com", session.user.email)
        assertEquals(nowMillis + 1_800_000L, session.expiresAtEpochMillis)
        assertSame(session, sessionManager.currentSession.value)
    }

    @Test
    fun login_doesNotSendKdfSalt_andStoresSession() = runTest(dispatcher) {
        val result = repository.login("ana@example.com", PASSWORD)

        assertTrue(result is AuthResult.Success)
        assertEquals(1, api.loginRequests.size)
        assertEquals("ana@example.com", api.loginRequests.single().email)
        assertNotNull(api.loginRequests.single().authHash)
        assertTrue(api.registerRequests.isEmpty())
        assertNotNull(sessionManager.currentSession.value)
    }

    @Test
    fun login_withInvalidCredentials_returnsGenericError() = runTest(dispatcher) {
        api.enqueueLoginError(httpError(401, "INVALID_CREDENTIALS"))

        val result = repository.login("ana@example.com", PASSWORD)

        assertEquals(AuthResult.Failure(AuthError.INVALID_CREDENTIALS), result)
        assertNull(sessionManager.currentSession.value)
    }

    @Test
    fun register_withSaltChanged_retriesOnceAndSucceeds() = runTest(dispatcher) {
        api.enqueueRegisterError(httpError(409, "SALT_CHANGED"))

        val result = repository.register("ana@example.com", PASSWORD)

        assertTrue(result is AuthResult.Success)
        assertEquals(2, api.saltRequests.size)
        assertEquals(2, api.registerRequests.size)
    }

    @Test
    fun register_withSaltChangedTwice_failsWithoutLooping() = runTest(dispatcher) {
        api.enqueueRegisterError(httpError(409, "SALT_CHANGED"))
        api.enqueueRegisterError(httpError(409, "SALT_CHANGED"))

        val result = repository.register("ana@example.com", PASSWORD)

        assertEquals(AuthResult.Failure(AuthError.VALIDATION), result)
        assertEquals(2, api.saltRequests.size)
        assertEquals(2, api.registerRequests.size)
    }

    @Test
    fun register_withEmailTaken_mapsToEmailTaken() = runTest(dispatcher) {
        api.enqueueRegisterError(httpError(409, "EMAIL_TAKEN"))

        assertEquals(
            AuthResult.Failure(AuthError.EMAIL_TAKEN),
            repository.register("ana@example.com", PASSWORD),
        )
    }

    @Test
    fun register_withRateLimit_mapsToRateLimited() = runTest(dispatcher) {
        api.enqueueRegisterError(httpError(429, "RATE_LIMITED"))

        assertEquals(
            AuthResult.Failure(AuthError.RATE_LIMITED),
            repository.register("ana@example.com", PASSWORD),
        )
    }

    @Test
    fun login_withNetworkFailure_mapsToNetwork() = runTest(dispatcher) {
        api.enqueueSaltError(IOException("offline"))

        assertEquals(
            AuthResult.Failure(AuthError.NETWORK),
            repository.login("ana@example.com", PASSWORD),
        )
        assertTrue(api.loginRequests.isEmpty())
    }

    @Test
    fun register_withInvalidSaltSize_isRejectedBeforeNetworkCall() = runTest(dispatcher) {
        api.saltResponse = SaltDto(
            salt = Base64.getEncoder().encodeToString(ByteArray(8) { 1 }),
            kdfVersion = 1,
            kdfIterations = 1,
        )

        assertEquals(
            AuthResult.Failure(AuthError.VALIDATION),
            repository.register("ana@example.com", PASSWORD),
        )
        assertTrue(api.registerRequests.isEmpty())
    }

    @Test
    fun register_withInvalidBase64Salt_isRejected() = runTest(dispatcher) {
        api.saltResponse = SaltDto(salt = "%%%not-base64%%%", kdfVersion = 1, kdfIterations = 1)

        assertEquals(
            AuthResult.Failure(AuthError.VALIDATION),
            repository.register("ana@example.com", PASSWORD),
        )
    }

    @Test
    fun register_withUnsupportedKdfVersion_isRejected() = runTest(dispatcher) {
        api.saltResponse = SaltDto(
            salt = Base64.getEncoder().encodeToString(ByteArray(16) { 1 }),
            kdfVersion = 2,
            kdfIterations = 1,
        )

        assertEquals(
            AuthResult.Failure(AuthError.VALIDATION),
            repository.register("ana@example.com", PASSWORD),
        )
        assertTrue(api.registerRequests.isEmpty())
    }

    @Test
    fun register_withIterationsAboveMaximum_isRejected() = runTest(dispatcher) {
        api.saltResponse = SaltDto(
            salt = Base64.getEncoder().encodeToString(ByteArray(16) { 1 }),
            kdfVersion = 1,
            kdfIterations = CryptoManager.MAX_ACCEPTED_ITERATIONS + 1,
        )

        assertEquals(
            AuthResult.Failure(AuthError.VALIDATION),
            repository.register("ana@example.com", PASSWORD),
        )
    }

    @Test
    fun register_withMissingToken_isRejected() = runTest(dispatcher) {
        api.registerResponse = FakeSecureUpApi.authResponse(accessToken = "")

        assertEquals(
            AuthResult.Failure(AuthError.VALIDATION),
            repository.register("ana@example.com", PASSWORD),
        )
        assertNull(sessionManager.currentSession.value)
    }

    private companion object {
        const val PASSWORD = "contrasenaMaestra123"
    }
}
