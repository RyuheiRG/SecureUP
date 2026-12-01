package com.secureup.app.data.remote

import com.secureup.app.data.repository.SessionManager
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.converter.scalars.ScalarsConverterFactory

/**
 * Construye los clientes HTTP de la app.
 *
 * - HIBP se consulta directo desde el dispositivo con k-anonimato y sin token.
 * - El backend propio usa `BuildConfig.API_BASE_URL` y el `AuthInterceptor`.
 *
 * No se instala `HttpLoggingInterceptor`: registraría `Authorization` y los
 * cuerpos de auth. Los timeouts siguen el contrato (`BACKEND.md` §11): 10 s de
 * conexión y 20 s de lectura.
 */
object NetworkModule {

    private const val HIBP_BASE_URL = "https://api.pwnedpasswords.com/"
    private const val CONNECT_TIMEOUT_SECONDS = 10L
    private const val READ_TIMEOUT_SECONDS = 20L

    fun createHibpApi(): HibpApi = Retrofit.Builder()
        .baseUrl(HIBP_BASE_URL)
        .addConverterFactory(ScalarsConverterFactory.create())
        .build()
        .create(HibpApi::class.java)

    fun createSecureUpApi(baseUrl: String, sessionManager: SessionManager): SecureUpApi {
        val client = OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .addInterceptor(AuthInterceptor(sessionManager))
            .build()

        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(SecureUpApi::class.java)
    }
}
