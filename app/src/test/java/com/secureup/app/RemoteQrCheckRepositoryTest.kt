package com.secureup.app

import com.secureup.app.data.remote.QrCheckResponseDto
import com.secureup.app.data.repository.RemoteQrCheckRepository
import com.secureup.app.data.repository.SessionManager
import com.secureup.app.domain.repository.QrCheckOutcome
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RemoteQrCheckRepositoryTest {

    private val dispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(dispatcher)

    private val api = FakeSecureUpApi()
    private val sessionManager = SessionManager()
    private val repository = RemoteQrCheckRepository(
        api = api,
        sessionManager = sessionManager,
        ioDispatcher = dispatcher,
    )

    @Before
    fun signIn() {
        sessionManager.signIn(testSession())
    }

    @Test
    fun safeVerdict_returnsCheckedWithoutDanger() = runTest(dispatcher) {
        api.checkResponse = QrCheckResponseDto(verdict = "SAFE", cached = true)

        val outcome = repository.check("https://example.com/")

        assertEquals(
            QrCheckOutcome.Checked(dangerous = false, threats = emptyList(), cached = true),
            outcome,
        )
        assertEquals("https://example.com/", api.checkRequests.single().url)
    }

    @Test
    fun dangerousVerdict_returnsThreats() = runTest(dispatcher) {
        api.checkResponse = QrCheckResponseDto(
            verdict = "DANGEROUS",
            threats = listOf("MALWARE", "SOCIAL_ENGINEERING"),
        )

        val outcome = repository.check("http://testsafebrowsing.appspot.com/s/malware.html")

        assertEquals(
            QrCheckOutcome.Checked(
                dangerous = true,
                threats = listOf("MALWARE", "SOCIAL_ENGINEERING"),
                cached = false,
            ),
            outcome,
        )
    }

    @Test
    fun upstreamError_returnsUpstreamUnavailable() = runTest(dispatcher) {
        api.enqueueCheckError(httpError(503, "UPSTREAM_UNAVAILABLE"))

        assertEquals(
            QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.UPSTREAM),
            repository.check("https://example.com/"),
        )
    }

    @Test
    fun rateLimit_readsRetryAfter() = runTest(dispatcher) {
        api.enqueueCheckError(httpError(429, "RATE_LIMITED", retryAfter = "30"))

        assertEquals(
            QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.RATE_LIMITED, retryAfterSeconds = 30),
            repository.check("https://example.com/"),
        )
    }

    @Test
    fun expiredToken_expiresSessionAndReturnsUnauthorized() = runTest(dispatcher) {
        api.enqueueCheckError(httpError(401, "TOKEN_EXPIRED"))

        val outcome = repository.check("https://example.com/")

        assertEquals(QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.UNAUTHORIZED), outcome)
        assertNull(sessionManager.currentSession.value)
    }

    @Test
    fun networkFailure_returnsNetworkUnavailable() = runTest(dispatcher) {
        api.enqueueCheckError(IOException("timeout"))

        assertEquals(
            QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.NETWORK),
            repository.check("https://example.com/"),
        )
    }

    @Test
    fun nonHttpUrl_isNotSentToBackend() = runTest(dispatcher) {
        val outcome = repository.check("javascript:alert(1)")

        assertEquals(QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.NETWORK), outcome)
        assertTrue(api.checkRequests.isEmpty())
    }

    @Test
    fun serverError_returnsUpstreamUnavailable() = runTest(dispatcher) {
        api.enqueueCheckError(httpError(500, "INTERNAL_ERROR"))

        assertEquals(
            QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.UPSTREAM),
            repository.check("https://example.com/"),
        )
    }
}
