package com.secureup.app.data.repository

import com.secureup.app.domain.model.AuthSession
import com.secureup.app.domain.model.User
import com.secureup.app.domain.repository.AuthError
import com.secureup.app.domain.repository.AuthRepository
import com.secureup.app.domain.repository.AuthResult
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.delay

/**
 * Repositorio de autenticación simulado en memoria.
 *
 * **Solo para pruebas.** Vive en `src/test` a propósito: la app usa
 * [RemoteAuthRepository] a través de `AppContainer` y ningún binario de
 * producción incluye este doble ni sus credenciales ficticias.
 *
 * Acepta cualquier correo válido con contraseña de al menos 12 caracteres,
 * excepto "error@test.com", que siempre falla para probar casos de error.
 */
class FakeAuthRepository(
    private val delayMs: Long = 800L,
) : AuthRepository {

    override suspend fun login(email: String, password: String): AuthResult {
        if (delayMs > 0) delay(delayMs)

        val cleanEmail = email.trim()
        if (cleanEmail.equals("error@test.com", ignoreCase = true)) {
            return AuthResult.Failure(AuthError.INVALID_CREDENTIALS)
        }

        if (cleanEmail.contains("@") && password.length >= 12) {
            return AuthResult.Success(fakeSession(cleanEmail))
        }

        return AuthResult.Failure(AuthError.INVALID_CREDENTIALS)
    }

    override suspend fun register(email: String, password: String): AuthResult {
        if (delayMs > 0) delay(delayMs)

        val cleanEmail = email.trim()
        if (cleanEmail.equals("error@test.com", ignoreCase = true)) {
            return AuthResult.Failure(AuthError.EMAIL_TAKEN)
        }

        if (cleanEmail.contains("@") && password.length >= 12) {
            return AuthResult.Success(fakeSession(cleanEmail))
        }

        return AuthResult.Failure(AuthError.VALIDATION)
    }

    private fun fakeSession(email: String): AuthSession = AuthSession(
        user = User(id = "fake-user-id-123", email = email),
        accessToken = "fake-token",
        expiresAtEpochMillis = Long.MAX_VALUE,
        vaultKey = fakeVaultKey(),
    )

    private fun fakeVaultKey(): SecretKey = SecretKeySpec(ByteArray(32), "AES")
}
