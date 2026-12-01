package com.secureup.app.domain.repository

/**
 * Resultado de consultar una URL en el backend (proxy de Google Safe Browsing).
 *
 * [Checked.dangerous] es la única señal remota que importa: si es `true`, el
 * veredicto final será peligroso aunque el análisis local no detecte nada.
 *
 * [Unavailable] significa que **no hubo verificación**: la UI debe conservar el
 * veredicto local y avisar que no se pudo comprobar en línea.
 */
sealed interface QrCheckOutcome {

    data class Checked(
        val dangerous: Boolean,
        val threats: List<String>,
        val cached: Boolean,
    ) : QrCheckOutcome

    /**
     * [retryAfterSeconds] solo viene con [Reason.RATE_LIMITED] cuando el
     * servidor incluye `Retry-After`.
     */
    data class Unavailable(
        val reason: Reason,
        val retryAfterSeconds: Long? = null,
    ) : QrCheckOutcome

    enum class Reason {
        /** Safe Browsing no respondió o devolvió error (503). */
        UPSTREAM,

        /** Sin red, timeout o error de transporte. */
        NETWORK,

        /** Límite de consultas (429). No se reintenta automáticamente. */
        RATE_LIMITED,

        /** El JWT venció o es inválido: hay que volver a iniciar sesión. */
        UNAUTHORIZED,
    }
}

/**
 * Verificación de URL contra el backend. El análisis heurístico local vive en
 * `UrlAnalyzer` y se combina en el ViewModel.
 */
interface QrCheckRepository {
    suspend fun check(url: String): QrCheckOutcome
}
