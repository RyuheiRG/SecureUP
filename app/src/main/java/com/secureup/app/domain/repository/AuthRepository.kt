package com.secureup.app.domain.repository

import com.secureup.app.domain.model.User
import javax.crypto.SecretKey

/**
 * Resultado de las operaciones de autenticación.
 *
 * [Success] lleva el JWT y la clave del vault para que el `SessionManager` los
 * mantenga en memoria. No se guardan en disco en esta fase.
 */
sealed interface AuthResult {
    class Success(
        val user: User,
        val accessToken: String,
        val vaultKey: SecretKey,
        val expiresInSeconds: Long,
    ) : AuthResult {
        /** Nunca imprimir el token ni la clave si el resultado acaba en un log. */
        override fun toString(): String = "AuthResult.Success(<redacted>)"
    }

    /**
     * [reason] es un código interno (por ejemplo `INVALID_CREDENTIALS`), no un
     * texto para mostrar: la UI usa mensajes genéricos de `strings.xml`.
     */
    data class Failure(val reason: String) : AuthResult
}

/**
 * Interfaz para el repositorio de autenticación.
 */
interface AuthRepository {
    suspend fun login(email: String, password: String): AuthResult
    suspend fun register(email: String, password: String): AuthResult
}
