package com.secureup.app.domain.repository

import com.secureup.app.domain.model.AuthSession

/**
 * Error de autenticación ya normalizado.
 *
 * La UI traduce cada valor a un texto de `strings.xml`; nunca se muestra el
 * `message` del servidor. `INVALID_CREDENTIALS` conserva un mensaje genérico
 * incluso cuando el correo no existe, para no filtrar qué cuentas están dadas
 * de alta.
 */
enum class AuthError {
    INVALID_CREDENTIALS,
    EMAIL_TAKEN,
    RATE_LIMITED,
    VALIDATION,
    NETWORK,
    SERVER,
    UNKNOWN,
}

/**
 * Resultado de las operaciones de autenticación.
 */
sealed interface AuthResult {

    /**
     * Sesión completa: usuario, JWT con expiración y `vaultKey` en memoria.
     * [user] se expone por comodidad para las pantallas existentes.
     */
    data class Success(val session: AuthSession) : AuthResult {
        val user get() = session.user
    }

    data class Failure(val error: AuthError) : AuthResult
}

/**
 * Interfaz para el repositorio de autenticación.
 *
 * `password` es la contraseña maestra en claro: el repositorio la convierte a
 * `CharArray` para poder borrarla y nunca la guarda ni la envía.
 */
interface AuthRepository {
    suspend fun login(email: String, password: String): AuthResult
    suspend fun register(email: String, password: String): AuthResult
}
