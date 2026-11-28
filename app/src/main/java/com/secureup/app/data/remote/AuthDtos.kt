package com.secureup.app.data.remote

import com.google.gson.annotations.SerializedName

/**
 * Respuesta de `GET /api/auth/salt`.
 *
 * Los campos son nullable porque Gson no respeta los tipos no-null de Kotlin:
 * si el servidor responde algo incompleto, el repositorio debe poder rechazarlo
 * sin lanzar una excepción.
 */
data class SaltResponse(
    @SerializedName("salt") val salt: String? = null,
    @SerializedName("kdf_version") val kdfVersion: Int? = null,
    @SerializedName("kdf_iterations") val kdfIterations: Int? = null,
)

/**
 * Cuerpo de `POST /api/auth/register`. Los nombres van en snake_case porque
 * así los define el contrato del backend.
 */
data class RegisterRequest(
    @SerializedName("email") val email: String,
    @SerializedName("auth_hash") val authHash: String,
    @SerializedName("kdf_salt") val kdfSalt: String,
    @SerializedName("kdf_version") val kdfVersion: Int,
    @SerializedName("kdf_iterations") val kdfIterations: Int,
)

/** Cuerpo de `POST /api/auth/login`. */
data class LoginRequest(
    @SerializedName("email") val email: String,
    @SerializedName("auth_hash") val authHash: String,
)

/** Respuesta común de registro y login. */
data class AuthResponse(
    @SerializedName("access_token") val accessToken: String? = null,
    @SerializedName("token_type") val tokenType: String? = null,
    @SerializedName("expires_in") val expiresIn: Long? = null,
    @SerializedName("user") val user: AuthUserDto? = null,
)

/** Usuario dentro de [AuthResponse]. */
data class AuthUserDto(
    @SerializedName("id") val id: String? = null,
    @SerializedName("email") val email: String? = null,
)

/**
 * Formato único de error del backend:
 * `{ "error": { "code": "...", "message": "...", "request_id": "..." } }`.
 * Solo se lee `code`; el mensaje puede contener detalles internos.
 */
data class ApiErrorResponse(
    @SerializedName("error") val error: ApiErrorBody? = null,
)

data class ApiErrorBody(
    @SerializedName("code") val code: String? = null,
)
