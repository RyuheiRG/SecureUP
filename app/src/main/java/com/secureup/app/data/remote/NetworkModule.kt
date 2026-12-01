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
 * Cada servicio tiene su propio `Retrofit`: HIBP usa texto plano y el backend
 * de SecureUP usa JSON. La URL base del backend llega desde `BuildConfig`, que
 * la cambia según el tipo de build (emulador en debug, HTTPS en release).
 *
 * No se instala `HttpLoggingInterceptor`: registraría `Authorization` y los
 * cuerpos de auth. Los timeouts siguen el contrato: 10 s de conexión y 20 s de
 * lectura.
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

    fun createAuthApi(baseUrl: String): AuthApi {
        require(baseUrl.endsWith("/")) { "Base URL must end with '/'" }
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AuthApi::class.java)
    }

    /**
     * Cliente de los endpoints autenticados. `AuthInterceptor` añade el JWT de
     * la sesión en memoria; las rutas `api/auth/…` quedan fuera.
     */
    fun createQrCheckApi(baseUrl: String, sessionManager: SessionManager): QrCheckApi {
        require(baseUrl.endsWith("/")) { "Base URL must end with '/'" }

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
            .create(QrCheckApi::class.java)
    }
}
