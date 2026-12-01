package com.secureup.app.data.remote

import com.google.gson.Gson
import com.google.gson.JsonParseException
import java.io.IOException
import retrofit2.Response

/**
 * Lectura común de los errores HTTP del backend.
 *
 * Se usa el mismo formato en todos los endpoints —
 * `{ "error": { "code", "message", "request_id" } }` — y **solo** se conserva
 * `code`: el `message` puede contener detalles internos del servidor y nunca se
 * muestra al usuario. La UI traduce el código a `strings.xml`.
 */
object ApiErrors {

    private val gson = Gson()

    /** Código estable del cuerpo de error, o `null` si no se puede leer. */
    fun code(response: Response<*>): String? {
        val errorBody = response.errorBody() ?: return null
        return try {
            val text = errorBody.string()
            if (text.isBlank()) {
                null
            } else {
                gson.fromJson(text, ApiErrorResponse::class.java)
                    ?.error
                    ?.code
                    ?.takeIf { it.isNotBlank() }
            }
        } catch (e: JsonParseException) {
            null
        } catch (e: IOException) {
            null
        } finally {
            errorBody.close()
        }
    }

    /** Segundos que pide el servidor esperar (solo en respuestas 429). */
    fun retryAfterSeconds(response: Response<*>): Long? =
        response.headers()["Retry-After"]?.toLongOrNull()
}
