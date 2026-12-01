package com.secureup.app.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * Cliente de los endpoints de autenticación del backend SecureUP.
 *
 * Solo se envía `auth_hash` (derivado de la contraseña maestra en el
 * dispositivo); la contraseña nunca viaja por la red.
 */
interface AuthApi {

    /** Devuelve el salt y los parámetros del KDF del usuario (o uno pendiente). */
    @GET("api/auth/salt")
    suspend fun getSalt(@Query("email") email: String): Response<SaltResponse>

    /** Registra la cuenta y devuelve el JWT de la sesión. */
    @POST("api/auth/register")
    suspend fun register(@Body request: RegisterRequest): Response<AuthResponse>

    /** Inicia sesión y devuelve el JWT de la sesión. */
    @POST("api/auth/login")
    suspend fun login(@Body request: LoginRequest): Response<AuthResponse>
}
