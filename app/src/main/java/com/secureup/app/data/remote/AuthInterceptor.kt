package com.secureup.app.data.remote

import com.secureup.app.data.repository.SessionManager
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Agrega `Authorization: Bearer <jwt>` a las peticiones autenticadas.
 *
 * Reglas:
 * - No toca las rutas públicas `api/auth/…`: por contrato no llevan token.
 * - Solo agrega el header si hay sesión y el token aún no venció.
 * - No imprime nada: ni el token ni la URL completa acaban en logs.
 */
class AuthInterceptor(
    private val sessionManager: SessionManager,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val isPublicAuth = request.url().encodedPath().startsWith(PUBLIC_AUTH_PREFIX)
        val session = sessionManager.currentSession.value

        if (isPublicAuth || session == null || session.isExpired()) {
            return chain.proceed(request)
        }

        val authenticated = request.newBuilder()
            .header("Authorization", "Bearer ${session.accessToken}")
            .build()
        return chain.proceed(authenticated)
    }

    private companion object {
        const val PUBLIC_AUTH_PREFIX = "/api/auth/"
    }
}
