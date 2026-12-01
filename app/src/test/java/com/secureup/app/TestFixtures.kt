package com.secureup.app

import com.secureup.app.domain.model.AuthSession
import com.secureup.app.domain.model.User
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import okhttp3.MediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody
import retrofit2.HttpException
import retrofit2.Response

private val JSON_MEDIA_TYPE: MediaType = MediaType.parse("application/json")!!

/**
 * Construye un `HttpException` real de Retrofit con el cuerpo de error del
 * contrato. Permite conservar `Retry-After` y que `ApiErrorParser` lo lea igual
 * que en producción.
 *
 * Nota: Retrofit 2.12 arrastra okhttp 3.14.9, así que aquí se usa la API Java
 * (`MediaType.parse`, `ResponseBody.create`) y no las extensiones Kotlin.
 */
fun httpError(
    status: Int,
    code: String,
    retryAfter: String? = null,
): HttpException {
    val body = ResponseBody.create(
        JSON_MEDIA_TYPE,
        """{"error":{"code":"$code","message":"ignored","request_id":"req-test"}}""",
    )
    val rawBuilder = okhttp3.Response.Builder()
        .code(status)
        .message("error")
        .protocol(Protocol.HTTP_1_1)
        .request(Request.Builder().url("http://localhost/").build())
        .body(body)
    retryAfter?.let { rawBuilder.header("Retry-After", it) }
    return HttpException(Response.error<Any>(body, rawBuilder.build()))
}

/** Sesión válida para pruebas; el token y la clave son ficticios. */
fun testSession(expiresAtEpochMillis: Long = Long.MAX_VALUE): AuthSession = AuthSession(
    user = User(id = "user-id", email = "ana@example.com"),
    accessToken = "test-jwt-token",
    expiresAtEpochMillis = expiresAtEpochMillis,
    vaultKey = fakeVaultKey(),
)

fun fakeVaultKey(): SecretKey = SecretKeySpec(ByteArray(32), "AES")
