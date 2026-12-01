package com.secureup.app.data.remote

import com.google.gson.annotations.SerializedName

/**
 * DTOs del backend SecureUP.
 *
 * Los nombres `snake_case` son parte del contrato (`BACKEND.md` §5 y §11) y los
 * DTOs de Retrofit dependen de ellos: no se renombran sin actualizar el
 * contrato y avisar al equipo del backend. Los parámetros del KDF se reciben
 * como datos no confiables y se validan en `CryptoManager`.
 */

data class SaltDto(
    @SerializedName("salt") val salt: String,
    @SerializedName("kdf_version") val kdfVersion: Int,
    @SerializedName("kdf_iterations") val kdfIterations: Int,
)

data class RegisterRequestDto(
    @SerializedName("email") val email: String,
    @SerializedName("auth_hash") val authHash: String,
    @SerializedName("kdf_salt") val kdfSalt: String,
    @SerializedName("kdf_version") val kdfVersion: Int,
    @SerializedName("kdf_iterations") val kdfIterations: Int,
)

data class LoginRequestDto(
    @SerializedName("email") val email: String,
    @SerializedName("auth_hash") val authHash: String,
)

data class AuthResponseDto(
    @SerializedName("access_token") val accessToken: String,
    @SerializedName("token_type") val tokenType: String? = null,
    @SerializedName("expires_in") val expiresInSeconds: Long,
    @SerializedName("user") val user: UserDto,
)

data class UserDto(
    @SerializedName("id") val id: String,
    @SerializedName("email") val email: String,
)

data class QrCheckRequestDto(
    @SerializedName("url") val url: String,
)

data class QrCheckResponseDto(
    @SerializedName("verdict") val verdict: String,
    @SerializedName("threats") val threats: List<String>? = null,
    @SerializedName("checked_at") val checkedAt: String? = null,
    @SerializedName("cached") val cached: Boolean = false,
)
