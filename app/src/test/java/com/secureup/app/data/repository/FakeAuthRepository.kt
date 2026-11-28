package com.secureup.app.data.repository

import com.secureup.app.domain.model.User
import com.secureup.app.domain.repository.AuthRepository
import com.secureup.app.domain.repository.AuthResult
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.delay

/**
 * Repositorio de autenticación simulado en memoria.
 * SOLO PARA DESARROLLO Y PRUEBAS.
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
            return AuthResult.Failure("Credenciales incorrectas")
        }

        if (cleanEmail.contains("@") && password.length >= 12) {
            return AuthResult.Success(
                user = User(
                    id = "fake-user-id-123",
                    email = cleanEmail,
                ),
                accessToken = FAKE_ACCESS_TOKEN,
                vaultKey = fakeVaultKey(),
                expiresInSeconds = 1_800L,
            )
        }

        return AuthResult.Failure("Credenciales incorrectas")
    }

    override suspend fun register(email: String, password: String): AuthResult {
        if (delayMs > 0) delay(delayMs)

        val cleanEmail = email.trim()
        if (cleanEmail.equals("error@test.com", ignoreCase = true)) {
            return AuthResult.Failure("El correo electrónico ya se encuentra registrado")
        }

        if (cleanEmail.contains("@") && password.length >= 12) {
            return AuthResult.Success(
                user = User(
                    id = "fake-user-id-123",
                    email = cleanEmail,
                ),
                accessToken = FAKE_ACCESS_TOKEN,
                vaultKey = fakeVaultKey(),
                expiresInSeconds = 1_800L,
            )
        }

        return AuthResult.Failure("Error al registrar cuenta")
    }

    private fun fakeVaultKey() = SecretKeySpec(ByteArray(32), "AES")

    private companion object {
        const val FAKE_ACCESS_TOKEN = "fake-access-token"
    }
}
