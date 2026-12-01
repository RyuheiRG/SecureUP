package com.secureup.app

import com.secureup.app.data.remote.AuthResponseDto
import com.secureup.app.data.remote.LoginRequestDto
import com.secureup.app.data.remote.QrCheckRequestDto
import com.secureup.app.data.remote.QrCheckResponseDto
import com.secureup.app.data.remote.RegisterRequestDto
import com.secureup.app.data.remote.SaltDto
import com.secureup.app.data.remote.SecureUpApi
import com.secureup.app.data.remote.UserDto
import java.util.Base64

/**
 * Doble de `SecureUpApi` para pruebas JVM. No usa red ni MockWebServer.
 *
 * Cada endpoint acumula las peticiones recibidas y permite encolar errores:
 * el primero de la cola se lanza y se elimina, así se pueden simular respuestas
 * consecutivas (por ejemplo, `SALT_CHANGED` y luego éxito).
 */
class FakeSecureUpApi : SecureUpApi {

    var saltResponse: SaltDto = SaltDto(
        salt = Base64.getEncoder().encodeToString(ByteArray(16) { 7 }),
        kdfVersion = 1,
        kdfIterations = 1,
    )
    var registerResponse: AuthResponseDto = authResponse()
    var loginResponse: AuthResponseDto = authResponse()
    var checkResponse: QrCheckResponseDto = QrCheckResponseDto(verdict = "SAFE")

    val saltRequests = mutableListOf<String>()
    val registerRequests = mutableListOf<RegisterRequestDto>()
    val loginRequests = mutableListOf<LoginRequestDto>()
    val checkRequests = mutableListOf<QrCheckRequestDto>()

    private val saltErrors = ArrayDeque<Throwable>()
    private val registerErrors = ArrayDeque<Throwable>()
    private val loginErrors = ArrayDeque<Throwable>()
    private val checkErrors = ArrayDeque<Throwable>()

    fun enqueueSaltError(error: Throwable) = saltErrors.addLast(error)
    fun enqueueRegisterError(error: Throwable) = registerErrors.addLast(error)
    fun enqueueLoginError(error: Throwable) = loginErrors.addLast(error)
    fun enqueueCheckError(error: Throwable) = checkErrors.addLast(error)

    override suspend fun getSalt(email: String): SaltDto {
        saltRequests += email
        saltErrors.removeFirstOrNull()?.let { throw it }
        return saltResponse
    }

    override suspend fun register(body: RegisterRequestDto): AuthResponseDto {
        registerRequests += body
        registerErrors.removeFirstOrNull()?.let { throw it }
        return registerResponse
    }

    override suspend fun login(body: LoginRequestDto): AuthResponseDto {
        loginRequests += body
        loginErrors.removeFirstOrNull()?.let { throw it }
        return loginResponse
    }

    override suspend fun checkUrl(body: QrCheckRequestDto): QrCheckResponseDto {
        checkRequests += body
        checkErrors.removeFirstOrNull()?.let { throw it }
        return checkResponse
    }

    companion object {
        fun authResponse(
            accessToken: String = "jwt-token",
            expiresInSeconds: Long = 1_800,
            userId: String = "9b2f4c1e-7a3d-4e5f-8c6b-1d2e3f4a5b6c",
            email: String = "ana@example.com",
        ): AuthResponseDto = AuthResponseDto(
            accessToken = accessToken,
            tokenType = "Bearer",
            expiresInSeconds = expiresInSeconds,
            user = UserDto(id = userId, email = email),
        )
    }
}
