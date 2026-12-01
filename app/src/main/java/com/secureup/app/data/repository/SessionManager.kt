package com.secureup.app.data.repository

import com.secureup.app.domain.model.AuthSession
import com.secureup.app.domain.model.User
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Sesión activa en memoria.
 *
 * La contraseña maestra, la `vaultKey` y el JWT viven solo aquí: nada se
 * persiste en disco. Al cerrar sesión o al expirar el token se limpia todo el
 * estado en RAM.
 *
 * `currentUser` se conserva para las pantallas que solo muestran el correo.
 * Solo existe una forma de iniciar sesión: con [AuthSession] completo, para que
 * nunca haya un usuario "autenticado" sin token ni clave.
 */
class SessionManager {

    private val _currentSession = MutableStateFlow<AuthSession?>(null)
    val currentSession: StateFlow<AuthSession?> = _currentSession.asStateFlow()

    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser: StateFlow<User?> = _currentUser.asStateFlow()

    /**
     * Emite cuando el backend rechaza el token. La navegación escucha este flujo
     * para volver al Login limpiando la pila.
     */
    private val _sessionExpired = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val sessionExpired: SharedFlow<Unit> = _sessionExpired.asSharedFlow()

    val isAuthenticated: Boolean
        get() = _currentSession.value != null

    /** Guarda la sesión completa (usuario, token y clave del vault). */
    fun signIn(session: AuthSession) {
        _currentSession.value = session
        _currentUser.value = session.user
    }

    fun signOut() {
        _currentSession.value = null
        _currentUser.value = null
    }

    /**
     * Limpia la sesión y avisa a la navegación **solo** si había una activa.
     * Así un 401 repetido no dispara varias navegaciones al Login.
     */
    fun expire() {
        if (_currentSession.value == null) return
        _currentSession.value = null
        _currentUser.value = null
        _sessionExpired.tryEmit(Unit)
    }
}
