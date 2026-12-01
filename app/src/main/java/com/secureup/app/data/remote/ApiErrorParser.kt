package com.secureup.app.data.remote

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import retrofit2.Response

/**
 * Error HTTP del backend ya normalizado.
 *
 * Solo conserva el `code` estable, el estado HTTP y el `Retry-After`. El
 * `message` del servidor se descarta a propósito: la app traduce el `code` a
 * `strings.xml` y nunca muestra texto ajeno.
 */
class ApiException(
    val code: String?,
    val httpStatus: Int,
    val retryAfterSeconds: Long? = null,
) : Exception("HTTP $httpStatus${code?.let { " $it" } ?: ""}")

/**
 * Lee el cuerpo de error de Retrofit (`{"error": {...}}`) sin exponer detalles
 * internos. Cualquier fallo al parsear se traduce a `code = null`.
 */
object ApiErrorParser {

    private val gson = Gson()

    fun parse(response: Response<*>?): ApiException {
        val httpStatus = response?.code() ?: 0
        val retryAfterSeconds = response?.headers()
            ?.get("Retry-After")
            ?.toLongOrNull()

        val json = runCatching { response?.errorBody()?.string() }.getOrNull()
        val code = json
            ?.let { runCatching { gson.fromJson(it, ErrorEnvelope::class.java) }.getOrNull() }
            ?.error
            ?.code

        return ApiException(
            code = code,
            httpStatus = httpStatus,
            retryAfterSeconds = retryAfterSeconds,
        )
    }

    private data class ErrorEnvelope(
        @SerializedName("error") val error: ErrorBody?,
    )

    private data class ErrorBody(
        @SerializedName("code") val code: String?,
        // `message` y `request_id` existen en el contrato, pero no se usan en la app.
        @SerializedName("message") val message: String?,
        @SerializedName("request_id") val requestId: String?,
    )
}
