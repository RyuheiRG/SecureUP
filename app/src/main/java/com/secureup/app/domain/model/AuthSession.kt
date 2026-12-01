package com.secureup.app.domain.model

import javax.crypto.SecretKey

/**
 * Sesión autenticada que vive **solo en memoria**.
 *
 * Nunca se persiste en disco: al cerrar sesión (o al reiniciar la app) se
 * descarta. Guardar el JWT sin la `vaultKey` no aporta nada, porque el flujo
 * exige la contraseña maestra para derivar las claves otra vez, y persistirlo
 * aumentaría la superficie de ataque.
 *
 * No es `data class` a propósito: el `toString()` por defecto imprimiría el
 * token y la clave. Aquí solo se muestra el id del usuario y la expiración.
 *
 * TODO(sesión persistente): si más adelante se quiere recordar la sesión, usar
 * Jetpack DataStore + AES-GCM con clave en Android Keystore (regla 8 de
 * `AGENTS.md`), nunca SharedPreferences.
 */
class AuthSession(
    val user: User,
    val accessToken: String,
    val expiresAtEpochMillis: Long,
    val vaultKey: SecretKey,
) {

    /** `true` si el JWT ya venció según el reloj local. */
    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean =
        nowMillis >= expiresAtEpochMillis

    /** Sin token ni clave: seguro para logs y depuración. */
    override fun toString(): String =
        "AuthSession(userId=${user.id}, expiresAt=$expiresAtEpochMillis)"
}
