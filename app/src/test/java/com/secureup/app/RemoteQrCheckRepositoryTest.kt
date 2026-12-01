package com.secureup.app

import com.secureup.app.data.remote.QrCheckApi
import com.secureup.app.data.remote.QrCheckRequest
import com.secureup.app.data.remote.QrCheckResponse
import com.secureup.app.data.repository.RemoteQrCheckRepository
import com.secureup.app.data.repository.SessionManager
import com.secureup.app.domain.repository.QrCheckOutcome
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

/**
 * Contrato de `POST /api/qr-check` sin red: `QrCheckApi` está doblada.
 *
 * Se verifica que el veredicto remoto se traduzca sin inventar datos, que los
 * fallos del servicio no se confundan con "seguro" y que un 401 cierre la sesión.
 */
class RemoteQrCheckRepositoryTest {

    private val api = FakeQrCheckApi()
    private val sessionManager = SessionManager().signInTestSession()
    private val repository = RemoteQrCheckRepository(
        api = api,
        sessionManager = sessionManager,
        ioDispatcher = Dispatchers.Unconfined,
    )

    @Test
    fun safeVerdict_returnsCheckedWithoutDanger() = runTest {
        api.response = Response.success(QrCheckResponse(verdict = "SAFE", cached = true))

        val outcome = repository.check("https://example.com/")

        assertEquals(
            QrCheckOutcome.Checked(dangerous = false, threats = emptyList(), cached = true),
            outcome,
        )
        assertEquals("https://example.com/", api.requests.single().url)
    }

    @Test
    fun dangerousVerdict_returnsThreats() = runTest {
        api.response = Response.success(
            QrCheckResponse(
                verdict = "DANGEROUS",
                threats = listOf("MALWARE", "SOCIAL_ENGINEERING"),
            )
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
    fun unknownVerdict_isTreatedAsUnavailable() = runTest {
        api.response = Response.success(QrCheckResponse(verdict = null))

        assertEquals(
            QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.UPSTREAM),
            repository.check("https://example.com/"),
        )
    }

    @Test
    fun upstreamError_returnsUpstreamUnavailable() = runTest {
        api.response = errorResponse(503, "UPSTREAM_UNAVAILABLE")

        assertEquals(
            QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.UPSTREAM),
            repository.check("https://example.com/"),
        )
    }

    @Test
    fun rateLimit_readsRetryAfter() = runTest {
        api.response = errorResponse(429, "RATE_LIMITED", retryAfter = "30")

        assertEquals(
            QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.RATE_LIMITED, retryAfterSeconds = 30),
            repository.check("https://example.com/"),
        )
    }

    @Test
    fun expiredToken_expiresSessionAndReturnsUnauthorized() = runTest {
        api.response = errorResponse(401, "TOKEN_EXPIRED")

        val outcome = repository.check("https://example.com/")

        assertEquals(QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.UNAUTHORIZED), outcome)
        assertFalse(sessionManager.isAuthenticated)
        assertNull(sessionManager.accessToken)
        assertNull(sessionManager.vaultKey)
    }

    @Test
    fun withoutSession_doesNotCallBackend() = runTest {
        val anonymous = SessionManager()
        val repository = RemoteQrCheckRepository(
            api = api,
            sessionManager = anonymous,
            ioDispatcher = Dispatchers.Unconfined,
        )

        val outcome = repository.check("https://example.com/")

        assertEquals(QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.UNAUTHORIZED), outcome)
        assertTrue(api.requests.isEmpty())
    }

    @Test
    fun networkFailure_returnsNetworkUnavailable() = runTest {
        api.error = IOException("timeout")

        assertEquals(
            QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.NETWORK),
            repository.check("https://example.com/"),
        )
    }

    @Test
    fun serverError_returnsUpstreamUnavailable() = runTest {
        api.response = errorResponse(500, "INTERNAL_ERROR")

        assertEquals(
            QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.UPSTREAM),
            repository.check("https://example.com/"),
        )
    }

    @Test
    fun nonHttpUrl_isNotSentToBackend() = runTest {
        val outcome = repository.check("javascript:alert(1)")

        assertEquals(QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.NETWORK), outcome)
        assertTrue(api.requests.isEmpty())
    }

    @Test
    fun urlWithEmbeddedCredentials_isNotSentToBackend() = runTest {
        val outcome = repository.check("https://banco.com@malicioso.example/")

        assertEquals(QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.NETWORK), outcome)
        assertTrue(api.requests.isEmpty())
    }

    private fun errorResponse(
        status: Int,
        code: String,
        retryAfter: String? = null,
    ): Response<QrCheckResponse> {
        val body = ResponseBody.create(
            JSON_MEDIA_TYPE,
            """{"error":{"code":"$code","message":"detalle interno","request_id":"req-1"}}""",
        )
        val rawBuilder = okhttp3.Response.Builder()
            .code(status)
            .message("error")
            .protocol(Protocol.HTTP_1_1)
            .request(Request.Builder().url("http://localhost/").build())
            .body(body)
        retryAfter?.let { rawBuilder.header("Retry-After", it) }
        return Response.error(body, rawBuilder.build())
    }

    private class FakeQrCheckApi : QrCheckApi {

        var response: Response<QrCheckResponse> = Response.success(QrCheckResponse(verdict = "SAFE"))
        var error: IOException? = null
        val requests = mutableListOf<QrCheckRequest>()

        override suspend fun checkUrl(request: QrCheckRequest): Response<QrCheckResponse> {
            requests += request
            error?.let { throw it }
            return response
        }
    }

    private companion object {
        val JSON_MEDIA_TYPE: MediaType = MediaType.parse("application/json")!!
    }
}
