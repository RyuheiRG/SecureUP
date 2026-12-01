package com.secureup.app

import com.secureup.app.data.crypto.CryptoManager
import com.secureup.app.data.remote.AuthApi
import com.secureup.app.data.remote.AuthResponse
import com.secureup.app.data.remote.AuthUserDto
import com.secureup.app.data.remote.LoginRequest
import com.secureup.app.data.remote.RegisterRequest
import com.secureup.app.data.remote.SaltResponse
import com.secureup.app.data.repository.RemoteAuthRepository
import com.secureup.app.domain.repository.AuthResult
import java.io.IOException
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

/**
 * Pruebas del repositorio real sin red: `AuthApi` está doblada.
 *
 * El `CryptoManager` baja el mínimo de iteraciones a 1 para no pagar 600 000
 * PBKDF2 por caso. La validación del mínimo real se prueba aparte con la
 * configuración de producción.
 */
class RemoteAuthRepositoryTest {

    private val salt = ByteArray(16) { it.toByte() }
    private val saltBase64 = Base64.getEncoder().encodeToString(salt)
    private val api = FakeAuthApi()
    private val repository = RemoteAuthRepository(
        api = api,
        cryptoManager = CryptoManager(minIterations = 1),
        ioDispatcher = Dispatchers.Unconfined,
    )

    @Test
    fun login_withValidResponse_returnsSessionAndSends32ByteHash() = runTest {
        api.saltResponse = Response.success(saltResponse())
        api.loginResponse = Response.success(authResponse())

        val result = repository.login(EMAIL, PASSWORD)

        assertTrue(result is AuthResult.Success)
        val success = result as AuthResult.Success
        assertEquals("jwt-test", success.accessToken)
        assertEquals(EMAIL, success.user.email)
        assertEquals(1_800L, success.expiresInSeconds)
        assertEquals("AES", success.vaultKey.algorithm)
        assertEquals(32, success.vaultKey.encoded.size)

        val request = api.lastLoginRequest
        assertNotNull(request)
        assertEquals(EMAIL, request!!.email)
        assertEquals(32, Base64.getDecoder().decode(request.authHash).size)
    }

    @Test
    fun login_withInvalidCredentials_returnsBackendCode() = runTest {
        api.saltResponse = Response.success(saltResponse())
        api.loginResponse = errorResponse(401, "INVALID_CREDENTIALS")

        val result = repository.login(EMAIL, PASSWORD)

        assertEquals("INVALID_CREDENTIALS", (result as AuthResult.Failure).reason)
    }

    @Test
    fun login_withIterationsBelowMinimum_failsBeforeCallingLogin() = runTest {
        api.saltResponse = Response.success(saltResponse(iterations = 1))
        val strictRepository = RemoteAuthRepository(
            api = api,
            cryptoManager = CryptoManager(), // mínimo de producción: 600 000
            ioDispatcher = Dispatchers.Unconfined,
        )

        val result = strictRepository.login(EMAIL, PASSWORD)

        assertEquals("CRYPTO_ERROR", (result as AuthResult.Failure).reason)
        assertEquals(0, api.loginCalls)
    }

    @Test
    fun login_withSaltOfWrongSize_failsBeforeDeriving() = runTest {
        val wrongSalt = Base64.getEncoder().encodeToString(ByteArray(15))
        api.saltResponse = Response.success(
            SaltResponse(salt = wrongSalt, kdfVersion = 1, kdfIterations = 1)
        )

        val result = repository.login(EMAIL, PASSWORD)

        assertEquals("INVALID_RESPONSE", (result as AuthResult.Failure).reason)
        assertEquals(0, api.loginCalls)
    }

    @Test
    fun login_withNetworkError_returnsNetworkFailure() = runTest {
        api.saltError = IOException("sin conexión")

        val result = repository.login(EMAIL, PASSWORD)

        assertEquals("NETWORK", (result as AuthResult.Failure).reason)
    }

    @Test
    fun login_whenSaltEndpointIsRateLimited_returnsBackendCode() = runTest {
        api.saltResponse = errorResponseForSalt(429, "RATE_LIMITED")

        val result = repository.login(EMAIL, PASSWORD)

        assertEquals("RATE_LIMITED", (result as AuthResult.Failure).reason)
        assertEquals(0, api.loginCalls)
    }

    @Test
    fun login_withMalformedSuccessBody_returnsInvalidResponse() = runTest {
        api.saltResponse = Response.success(saltResponse())
        api.loginResponse = Response.success(
            authResponse().copy(accessToken = null)
        )

        val result = repository.login(EMAIL, PASSWORD)

        assertEquals("INVALID_RESPONSE", (result as AuthResult.Failure).reason)
    }

    @Test
    fun register_sendsKdfFieldsAndReturnsSession() = runTest {
        api.saltResponse = Response.success(saltResponse())
        api.registerResponse = Response.success(authResponse())

        val result = repository.register(EMAIL, PASSWORD)

        assertTrue(result is AuthResult.Success)
        val request = api.lastRegisterRequest
        assertNotNull(request)
        assertEquals(EMAIL, request!!.email)
        assertEquals(saltBase64, request.kdfSalt)
        assertEquals(1, request.kdfVersion)
        assertEquals(1, request.kdfIterations)
        assertEquals(32, Base64.getDecoder().decode(request.authHash).size)
        assertEquals(1, api.registerCalls)
    }

    @Test
    fun register_withEmailTaken_returnsBackendCode() = runTest {
        api.saltResponse = Response.success(saltResponse())
        api.registerResponse = errorResponse(409, "EMAIL_TAKEN")

        val result = repository.register(EMAIL, PASSWORD)

        assertEquals("EMAIL_TAKEN", (result as AuthResult.Failure).reason)
    }

    @Test
    fun register_whenSaltChanged_retriesOnceWithFreshSalt() = runTest {
        api.saltResponse = Response.success(saltResponse())
        api.queuedRegisterResponses += errorResponse(409, "SALT_CHANGED")
        api.queuedRegisterResponses += Response.success(authResponse())

        val result = repository.register(EMAIL, PASSWORD)

        assertTrue(result is AuthResult.Success)
        // Un /salt por intento: el reintento vuelve a pedir salt y re-deriva.
        assertEquals(2, api.saltCalls)
        assertEquals(2, api.registerCalls)
    }

    @Test
    fun register_withSaltChangedTwice_failsWithoutLooping() = runTest {
        api.saltResponse = Response.success(saltResponse())
        api.queuedRegisterResponses += errorResponse(409, "SALT_CHANGED")
        api.queuedRegisterResponses += errorResponse(409, "SALT_CHANGED")

        val result = repository.register(EMAIL, PASSWORD)

        assertEquals("SALT_CHANGED", (result as AuthResult.Failure).reason)
        assertEquals(2, api.saltCalls)
        assertEquals(2, api.registerCalls)
    }

    @Test
    fun register_withUnsupportedKdfVersion_returnsCryptoError() = runTest {
        api.saltResponse = Response.success(saltResponse(version = 2))

        val result = repository.register(EMAIL, PASSWORD)

        assertEquals("CRYPTO_ERROR", (result as AuthResult.Failure).reason)
        assertEquals(0, api.registerCalls)
    }

    @Test
    fun register_withIterationsAboveMaximum_returnsCryptoError() = runTest {
        api.saltResponse = Response.success(
            saltResponse(iterations = CryptoManager.MAX_ACCEPTED_ITERATIONS + 1)
        )

        val result = repository.register(EMAIL, PASSWORD)

        assertEquals("CRYPTO_ERROR", (result as AuthResult.Failure).reason)
        assertEquals(0, api.registerCalls)
    }

    @Test
    fun register_withBlankToken_returnsInvalidResponse() = runTest {
        api.saltResponse = Response.success(saltResponse())
        api.registerResponse = Response.success(authResponse().copy(accessToken = ""))

        val result = repository.register(EMAIL, PASSWORD)

        assertEquals("INVALID_RESPONSE", (result as AuthResult.Failure).reason)
    }

    private fun saltResponse(iterations: Int = 1, version: Int = 1) = SaltResponse(
        salt = saltBase64,
        kdfVersion = version,
        kdfIterations = iterations,
    )

    private fun authResponse() = AuthResponse(
        accessToken = "jwt-test",
        tokenType = "Bearer",
        expiresIn = 1_800L,
        user = AuthUserDto(id = "user-id", email = EMAIL),
    )

    private fun errorResponse(status: Int, code: String): Response<AuthResponse> =
        Response.error(status, errorBody(code))

    private fun errorResponseForSalt(status: Int, code: String): Response<SaltResponse> =
        Response.error(status, errorBody(code))

    private fun errorBody(code: String): ResponseBody =
        ResponseBody.create(JSON_MEDIA_TYPE, errorJson(code))

    private fun errorJson(code: String): String =
        """{"error":{"code":"$code","message":"detalle interno","request_id":"req-1"}}"""

    private class FakeAuthApi : AuthApi {

        var saltResponse: Response<SaltResponse> = Response.success(SaltResponse())
        var loginResponse: Response<AuthResponse> = Response.success(AuthResponse())
        var registerResponse: Response<AuthResponse> = Response.success(AuthResponse())
        var saltError: IOException? = null

        /** Respuestas de registro en orden; la última se repite si la cola se vacía. */
        val queuedRegisterResponses = ArrayDeque<Response<AuthResponse>>()

        var loginCalls = 0
        var registerCalls = 0
        var saltCalls = 0
        var lastLoginRequest: LoginRequest? = null
        var lastRegisterRequest: RegisterRequest? = null

        override suspend fun getSalt(email: String): Response<SaltResponse> {
            saltCalls++
            saltError?.let { throw it }
            return saltResponse
        }

        override suspend fun register(request: RegisterRequest): Response<AuthResponse> {
            registerCalls++
            lastRegisterRequest = request
            return queuedRegisterResponses.removeFirstOrNull() ?: registerResponse
        }

        override suspend fun login(request: LoginRequest): Response<AuthResponse> {
            loginCalls++
            lastLoginRequest = request
            return loginResponse
        }
    }

    private companion object {
        const val EMAIL = "ana@example.com"
        const val PASSWORD = "contrasenaSegura123"
        val JSON_MEDIA_TYPE: MediaType = MediaType.parse("application/json")!!
    }
}
