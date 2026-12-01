package com.secureup.app.data.remote

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * Endpoints del backend propio de SecureUP.
 *
 * El `Authorization: Bearer <jwt>` lo agrega `AuthInterceptor`; aquí no se
 * declara ningún header de autenticación.
 *
 * `checkUrl` no se reintenta automáticamente: un POST repetido consumiría cuota
 * de Safe Browsing y podría duplicar el rate limit.
 */
interface SecureUpApi {

    @GET("api/auth/salt")
    suspend fun getSalt(@Query("email") email: String): SaltDto

    @POST("api/auth/register")
    suspend fun register(@Body body: RegisterRequestDto): AuthResponseDto

    @POST("api/auth/login")
    suspend fun login(@Body body: LoginRequestDto): AuthResponseDto

    @POST("api/qr-check")
    suspend fun checkUrl(@Body body: QrCheckRequestDto): QrCheckResponseDto
}
