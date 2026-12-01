package com.secureup.app

import com.secureup.app.data.repository.SessionManager
import com.secureup.app.domain.model.User
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * Datos ficticios compartidos por las pruebas JVM.
 *
 * No hay credenciales reales: el token y la clave existen solo en memoria y
 * nunca se envían a ningún servicio.
 */

fun testUser(email: String = "ana@example.com"): User = User(id = "user-id", email = email)

fun fakeVaultKey(): SecretKey = SecretKeySpec(ByteArray(32), "AES")

/** Deja una sesión válida en memoria para probar endpoints autenticados. */
fun SessionManager.signInTestSession(
    email: String = "ana@example.com",
    token: String = "test-jwt-token",
    expiresInSeconds: Long = 1_800L,
): SessionManager {
    signIn(
        user = testUser(email),
        accessToken = token,
        vaultKey = fakeVaultKey(),
        expiresInSeconds = expiresInSeconds,
    )
    return this
}
