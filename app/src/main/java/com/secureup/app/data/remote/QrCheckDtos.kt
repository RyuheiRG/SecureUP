package com.secureup.app.data.remote

import com.google.gson.annotations.SerializedName

/**
 * Cuerpo de `POST /api/qr-check`.
 *
 * Los nombres van en snake_case porque así los define el contrato del backend
 * (`BACKEND.md` §5.8).
 */
data class QrCheckRequest(
    @SerializedName("url") val url: String,
)

/**
 * Respuesta de `POST /api/qr-check`.
 *
 * Los campos son nullable porque Gson no respeta los tipos no-null de Kotlin:
 * el repositorio valida el veredicto antes de confiar en él.
 */
data class QrCheckResponse(
    @SerializedName("verdict") val verdict: String? = null,
    @SerializedName("threats") val threats: List<String>? = null,
    @SerializedName("checked_at") val checkedAt: String? = null,
    @SerializedName("cached") val cached: Boolean? = null,
)
