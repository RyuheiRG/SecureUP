package com.secureup.app.data.repository

import com.secureup.app.domain.model.User
import javax.crypto.SecretKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Sesión activa **solo en memoria**.
 *
 * Guarda el usuario, el JWT y la clave del vault (`vaultKey`). Nada de esto se
 * escribe en disco: al cerrar sesión se descartan las referencias y, con ellas,
 * el acceso a las claves. La contraseña maestra nunca se guarda aquí.
 */
class SessionManager {

    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser: StateFlow<User?> = _currentUser.asStateFlow()

    /** JWT de la sesión. Vive en RAM; nunca se loguea. */
    @Volatile
    var accessToken: String? = null
        private set

    /** Clave AES del vault. Vive en RAM; nunca sale del dispositivo. */
    @Volatile
    var vaultKey: SecretKey? = null
        private set

    /** Momento en que vence el JWT, para volver a desbloquear cuando toque. */
    @Volatile
    var tokenExpiresAtMillis: Long = 0L
        private set

    val isAuthenticated: Boolean
        get() = _currentUser.value != null

    fun signIn(
        user: User,
        accessToken: String,
        vaultKey: SecretKey,
        expiresInSeconds: Long,
    ) {
        require(accessToken.isNotBlank()) { "Access token must not be blank" }
        require(expiresInSeconds > 0L) { "Expiration must be positive" }

        this.accessToken = accessToken
        this.vaultKey = vaultKey
        tokenExpiresAtMillis = System.currentTimeMillis() + expiresInSeconds * 1_000L
        // El usuario se publica al final: quien observe el flujo ya tiene token y clave.
        _currentUser.value = user
    }

    fun signOut() {
        accessToken = null
        vaultKey = null
        tokenExpiresAtMillis = 0L
        _currentUser.value = null
    }
}
