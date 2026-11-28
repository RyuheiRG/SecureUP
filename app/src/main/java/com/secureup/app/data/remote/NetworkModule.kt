package com.secureup.app.data.remote

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.converter.scalars.ScalarsConverterFactory

/**
 * Construye los clientes HTTP de la app.
 *
 * Cada servicio tiene su propio `Retrofit`: HIBP usa texto plano y el backend
 * de SecureUP usa JSON. La URL base del backend llega desde `BuildConfig`, que
 * la cambia según el tipo de build (emulador en debug, HTTPS en release).
 */
object NetworkModule {

    private const val HIBP_BASE_URL = "https://api.pwnedpasswords.com/"

    fun createHibpApi(): HibpApi = Retrofit.Builder()
        .baseUrl(HIBP_BASE_URL)
        .addConverterFactory(ScalarsConverterFactory.create())
        .build()
        .create(HibpApi::class.java)

    fun createAuthApi(baseUrl: String): AuthApi {
        require(baseUrl.endsWith("/")) { "Base URL must end with '/'" }
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AuthApi::class.java)
    }
}
