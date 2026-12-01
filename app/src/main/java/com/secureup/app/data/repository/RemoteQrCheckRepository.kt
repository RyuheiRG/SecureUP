package com.secureup.app.data.repository

import com.secureup.app.data.remote.ApiErrorParser
import com.secureup.app.data.remote.ApiException
import com.secureup.app.data.remote.QrCheckRequestDto
import com.secureup.app.data.remote.SecureUpApi
import com.secureup.app.domain.repository.QrCheckOutcome
import com.secureup.app.domain.repository.QrCheckRepository
import java.io.IOException
import java.net.URI
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException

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
    private val api: SecureUpApi,
    private val sessionManager: SessionManager,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : QrCheckRepository {

    override suspend fun check(url: String): QrCheckOutcome = withContext(ioDispatcher) {
        if (!isAllowedUrl(url)) {
            return@withContext QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.NETWORK)
        }

        try {
            val response = api.checkUrl(QrCheckRequestDto(url = url))
            QrCheckOutcome.Checked(
                dangerous = response.verdict.equals(VERDICT_DANGEROUS, ignoreCase = true),
                threats = response.threats.orEmpty(),
                cached = response.cached,
            )
        } catch (e: HttpException) {
            fromHttpError(ApiErrorParser.parse(e.response()))
        } catch (e: IOException) {
            QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.NETWORK)
        }
    }

    private fun fromHttpError(error: ApiException): QrCheckOutcome = when {
        error.httpStatus == HTTP_UNAUTHORIZED -> {
            sessionManager.expire()
            QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.UNAUTHORIZED)
        }

        error.httpStatus == HTTP_TOO_MANY_REQUESTS || error.code == CODE_RATE_LIMITED ->
            QrCheckOutcome.Unavailable(
                reason = QrCheckOutcome.Reason.RATE_LIMITED,
                retryAfterSeconds = error.retryAfterSeconds,
            )

        error.httpStatus == HTTP_UNAVAILABLE || error.code == CODE_UPSTREAM_UNAVAILABLE ->
            QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.UPSTREAM)

        error.httpStatus >= HTTP_SERVER_ERROR ->
            QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.UPSTREAM)

        else -> QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.NETWORK)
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
