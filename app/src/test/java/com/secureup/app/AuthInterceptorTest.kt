package com.secureup.app

import com.secureup.app.data.remote.AuthInterceptor
import com.secureup.app.data.repository.SessionManager
import java.util.concurrent.TimeUnit
import okhttp3.Call
import okhttp3.Connection
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * El interceptor decide qué peticiones llevan `Authorization: Bearer`.
 *
 * Reglas verificadas:
 * - Las rutas públicas `api/auth/…` nunca llevan token.
 * - Con sesión vigente, el resto sí lo lleva.
 * - Con sesión vencida no se envía el token caducado.
 */
class AuthInterceptorTest {

    private val sessionManager = SessionManager()
    private val interceptor = AuthInterceptor(sessionManager)

    @Test
    fun protectedPath_withValidSession_addsBearerHeader() {
        sessionManager.signIn(testSession())

        val sent = RecordingChain(request("https://api.example/api/qr-check")).intercept(interceptor)

        assertEquals("Bearer test-jwt-token", sent.header("Authorization"))
    }

    @Test
    fun publicAuthPath_neverSendsToken() {
        sessionManager.signIn(testSession())

        val sent = RecordingChain(request("https://api.example/api/auth/login")).intercept(interceptor)

        assertNull(sent.header("Authorization"))
    }

    @Test
    fun expiredSession_doesNotSendStaleToken() {
        sessionManager.signIn(testSession(expiresAtEpochMillis = 1_000L))

        val sent = RecordingChain(request("https://api.example/api/qr-check")).intercept(interceptor)

        assertNull(sent.header("Authorization"))
    }

    @Test
    fun noSession_sendsNoHeader() {
        val sent = RecordingChain(request("https://api.example/api/qr-check")).intercept(interceptor)

        assertNull(sent.header("Authorization"))
    }

    private fun request(url: String): Request = Request.Builder().url(url).build()
}

/**
 * `Interceptor.Chain` mínimo de okhttp 3.14: devuelve la petición que recibe y
 * guarda la última enviada, sin red ni MockWebServer.
 */
private class RecordingChain(initial: Request) : Interceptor.Chain {

    private val original: Request = initial
    private var proceededRequest: Request = initial

    /** Ejecuta el interceptor y devuelve la petición que llegó a la red. */
    fun intercept(interceptor: Interceptor): Request {
        interceptor.intercept(this)
        return proceededRequest
    }

    override fun request(): Request = original

    override fun proceed(request: Request): Response {
        proceededRequest = request
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(ResponseBody.create(null, ""))
            .build()
    }

    override fun connection(): Connection? = null

    override fun call(): Call = throw UnsupportedOperationException("not needed in tests")

    override fun connectTimeoutMillis(): Int = 10_000

    override fun readTimeoutMillis(): Int = 20_000

    override fun writeTimeoutMillis(): Int = 20_000

    override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this

    override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this

    override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
}
