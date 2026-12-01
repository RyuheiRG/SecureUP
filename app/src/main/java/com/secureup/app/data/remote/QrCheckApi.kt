package com.secureup.app.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

/**
 * Cliente de `POST /api/qr-check` (proxy de Google Safe Browsing del backend).
 *
 * Devuelve `Response<QrCheckResponse>` para poder leer el cuerpo de error sin
 * lanzar excepciones, igual que [AuthApi]. El header `Authorization` lo agrega
 * [AuthInterceptor]: aquí no se declara ningún token.
 *
 * No se reintenta automáticamente: un POST repetido consumiría cuota de Safe
 * Browsing y podría duplicar el rate limit.
 */
interface QrCheckApi {

    @POST("api/qr-check")
    suspend fun checkUrl(@Body request: QrCheckRequest): Response<QrCheckResponse>
}
