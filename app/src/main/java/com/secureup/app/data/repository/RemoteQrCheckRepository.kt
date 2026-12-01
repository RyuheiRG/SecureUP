package com.secureup.app.data.repository

import com.google.gson.JsonParseException
import com.secureup.app.data.remote.ApiErrors
import com.secureup.app.data.remote.QrCheckApi
import com.secureup.app.data.remote.QrCheckRequest
import com.secureup.app.domain.repository.QrCheckOutcome
import com.secureup.app.domain.repository.QrCheckRepository
import java.io.IOException
import java.net.URI
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.Response

/**
 * Consulta `POST /api/qr-check` con el JWT de la sesión.
 *
 * - Solo llama al backend para URLs `http`/`https` bien formadas y sin
 *   usuario/contraseña embebidos. Cualquier otra cosa no se envía a Google.
 * - No reintenta: un POST repetido gastaría cuota y podría duplicar el 429.
 * - Un 401 limpia la sesión (`SessionManager.expire()`), y la navegación vuelve
 *   al Login.
 */
class RemoteQrCheckRepository(
    private val api: QrCheckApi,
    private val sessionManager: SessionManager,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : QrCheckRepository {

    override suspend fun check(url: String): QrCheckOutcome = withContext(ioDispatcher) {
        if (!isAllowedUrl(url)) {
            return@withContext QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.NETWORK)
        }

        // Sin sesión no hay JWT: el interceptor no añadiría el header y el
        // backend respondería 401. Se evita la petición inútil.
        if (!sessionManager.isAuthenticated || sessionManager.accessToken == null) {
            return@withContext QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.UNAUTHORIZED)
        }

        val response = try {
            api.checkUrl(QrCheckRequest(url = url))
        } catch (e: IOException) {
            return@withContext QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.NETWORK)
        } catch (e: JsonParseException) {
            // Cuerpo ilegible: se trata como fallo del servicio remoto.
            return@withContext QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.UPSTREAM)
        }

        if (!response.isSuccessful) {
            return@withContext fromHttpError(response)
        }

        val body = response.body()
            ?: return@withContext QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.UPSTREAM)
        val verdict = body.verdict?.uppercase()
        if (verdict != VERDICT_DANGEROUS && verdict != VERDICT_SAFE) {
            return@withContext QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.UPSTREAM)
        }

        QrCheckOutcome.Checked(
            dangerous = verdict == VERDICT_DANGEROUS,
            threats = body.threats.orEmpty(),
            cached = body.cached ?: false,
        )
    }

    private fun fromHttpError(response: Response<*>): QrCheckOutcome {
        val code = ApiErrors.code(response)
        return when {
            response.code() == HTTP_UNAUTHORIZED -> {
                sessionManager.expire()
                QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.UNAUTHORIZED)
            }

            response.code() == HTTP_TOO_MANY_REQUESTS || code == CODE_RATE_LIMITED ->
                QrCheckOutcome.Unavailable(
                    reason = QrCheckOutcome.Reason.RATE_LIMITED,
                    retryAfterSeconds = ApiErrors.retryAfterSeconds(response),
                )

            response.code() == HTTP_UNAVAILABLE || code == CODE_UPSTREAM_UNAVAILABLE ->
                QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.UPSTREAM)

            response.code() >= HTTP_SERVER_ERROR ->
                QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.UPSTREAM)

            else -> QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.NETWORK)
        }
    }

    /**
     * La URL nunca se visita: solo se valida el formato antes de enviarla. El
     * límite de 2048 caracteres es el del contrato.
     */
    private fun isAllowedUrl(url: String): Boolean {
        if (url.length > MAX_URL_LENGTH) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        return (scheme == "http" || scheme == "https") &&
            !uri.host.isNullOrBlank() &&
            uri.userInfo.isNullOrBlank()
    }

    private companion object {
        const val VERDICT_SAFE = "SAFE"
        const val VERDICT_DANGEROUS = "DANGEROUS"
        const val CODE_RATE_LIMITED = "RATE_LIMITED"
        const val CODE_UPSTREAM_UNAVAILABLE = "UPSTREAM_UNAVAILABLE"
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_TOO_MANY_REQUESTS = 429
        const val HTTP_UNAVAILABLE = 503
        const val HTTP_SERVER_ERROR = 500
        const val MAX_URL_LENGTH = 2048
    }
}
