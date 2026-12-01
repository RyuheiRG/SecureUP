package com.secureup.app.data.repository

import com.secureup.app.data.crypto.CryptoException
import com.secureup.app.data.crypto.CryptoManager
import com.secureup.app.data.crypto.KdfParams
import com.secureup.app.data.remote.ApiErrorParser
import com.secureup.app.data.remote.AuthResponseDto
import com.secureup.app.data.remote.LoginRequestDto
import com.secureup.app.data.remote.RegisterRequestDto
import com.secureup.app.data.remote.SecureUpApi
import com.secureup.app.domain.model.AuthSession
import com.secureup.app.domain.model.User
import com.secureup.app.domain.repository.AuthError
import com.secureup.app.domain.repository.AuthRepository
import com.secureup.app.domain.repository.AuthResult
import java.io.IOException
import java.util.Base64
import javax.crypto.SecretKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException

/**
 * Autenticación real contra el backend de SecureUP.
 *
 * Flujo (igual para registro y login):
 * 1. `GET /api/auth/salt` con el correo normalizado (`trim`).
 * 2. Decodifica el salt, exige 16 bytes y deriva `authHash` + `vaultKey` con
 *    [CryptoManager]. La validación de versión e iteraciones ya vive ahí.
 * 3. Registro: envía `auth_hash`, `kdf_salt`, `kdf_version` y `kdf_iterations`.
 *    Login: solo `email` y `auth_hash`.
 * 4. Guarda la sesión con `expiresAt = ahora + expires_in`.
 *
 * Seguridad:
 * - La contraseña maestra se convierte a `CharArray` y se borra siempre.
 * - `authHash` se borra en cuanto se envía; `vaultKey` solo vive en la sesión.
 * - No se registra nada: ni correo, ni hash, ni token, ni respuesta.
 * - Un `SALT_CHANGED` en registro repite el flujo **una vez** (el servidor pudo
 *   rotar el salt entre la consulta y el alta).
 */
class RemoteAuthRepository(
    private val api: SecureUpApi,
    private val cryptoManager: CryptoManager,
    private val sessionManager: SessionManager,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) : AuthRepository {

    override suspend fun login(email: String, password: String): AuthResult =
        authenticate(email = email.trim(), password = password, register = false)

    override suspend fun register(email: String, password: String): AuthResult =
        authenticate(email = email.trim(), password = password, register = true)

    private suspend fun authenticate(
        email: String,
        password: String,
        register: Boolean,
    ): AuthResult = withContext(ioDispatcher) {
        val passwordChars = password.toCharArray()
        try {
            attempt(
                email = email,
                passwordChars = passwordChars,
                register = register,
                retryOnSaltChanged = true,
            )
        } finally {
            passwordChars.fill('\u0000')
        }
    }

    private suspend fun attempt(
        email: String,
        passwordChars: CharArray,
        register: Boolean,
        retryOnSaltChanged: Boolean,
    ): AuthResult {
        val saltDto = try {
            api.getSalt(email)
        } catch (e: HttpException) {
            return failureFromHttp(e)
        } catch (e: IOException) {
            return AuthResult.Failure(AuthError.NETWORK)
        }

        val salt = decodeBase64(saltDto.salt)
            ?: return AuthResult.Failure(AuthError.VALIDATION)
        if (salt.size != CryptoManager.SALT_SIZE) {
            salt.fill(0)
            return AuthResult.Failure(AuthError.VALIDATION)
        }

        val params = KdfParams(
            version = saltDto.kdfVersion,
            iterations = saltDto.kdfIterations,
        )
        val derived = try {
            cryptoManager.deriveKeys(passwordChars, salt, params)
        } catch (e: IllegalArgumentException) {
            // Versión desconocida o iteraciones fuera de rango.
            salt.fill(0)
            return AuthResult.Failure(AuthError.VALIDATION)
        } catch (e: CryptoException) {
            salt.fill(0)
            return AuthResult.Failure(AuthError.UNKNOWN)
        }

        val authHash = derived.authHash
        return try {
            val response = try {
                if (register) {
                    api.register(
                        RegisterRequestDto(
                            email = email,
                            authHash = encodeBase64(authHash),
                            kdfSalt = encodeBase64(salt),
                            kdfVersion = params.version,
                            kdfIterations = params.iterations,
                        )
                    )
                } else {
                    api.login(
                        LoginRequestDto(
                            email = email,
                            authHash = encodeBase64(authHash),
                        )
                    )
                }
            } catch (e: HttpException) {
                val apiError = ApiErrorParser.parse(e.response())
                if (register && retryOnSaltChanged && apiError.code == CODE_SALT_CHANGED) {
                    return attempt(
                        email = email,
                        passwordChars = passwordChars,
                        register = true,
                        retryOnSaltChanged = false,
                    )
                }
                return mapFailure(apiError)
            } catch (e: IOException) {
                return AuthResult.Failure(AuthError.NETWORK)
            }

            val session = try {
                buildSession(response, derived.vaultKey)
            } catch (e: IllegalArgumentException) {
                return AuthResult.Failure(AuthError.VALIDATION)
            }

            sessionManager.signIn(session)
            AuthResult.Success(session)
        } finally {
            authHash.fill(0)
            salt.fill(0)
        }
    }

    private fun buildSession(response: AuthResponseDto, vaultKey: SecretKey): AuthSession {
        require(response.accessToken.isNotBlank()) { "Missing access token" }
        require(response.expiresInSeconds > 0) { "Invalid token lifetime" }
        require(response.user.id.isNotBlank()) { "Missing user id" }

        return AuthSession(
            user = User(id = response.user.id, email = response.user.email),
            accessToken = response.accessToken,
            expiresAtEpochMillis = nowMillis() + response.expiresInSeconds * 1_000L,
            vaultKey = vaultKey,
        )
    }

    private fun failureFromHttp(e: HttpException): AuthResult.Failure =
        mapFailure(ApiErrorParser.parse(e.response()))

    private fun mapFailure(error: com.secureup.app.data.remote.ApiException): AuthResult.Failure {
        val mapped = when (error.code) {
            CODE_INVALID_CREDENTIALS -> AuthError.INVALID_CREDENTIALS
            CODE_EMAIL_TAKEN -> AuthError.EMAIL_TAKEN
            CODE_RATE_LIMITED -> AuthError.RATE_LIMITED
            CODE_VALIDATION, CODE_SALT_CHANGED -> AuthError.VALIDATION
            CODE_INTERNAL -> AuthError.SERVER
            else -> if (error.httpStatus >= 500) AuthError.SERVER else AuthError.UNKNOWN
        }
        return AuthResult.Failure(mapped)
    }

    private fun decodeBase64(value: String): ByteArray? =
        runCatching { Base64.getDecoder().decode(value) }.getOrNull()

    private fun encodeBase64(value: ByteArray): String = Base64.getEncoder().encodeToString(value)

    private companion object {
        const val CODE_INVALID_CREDENTIALS = "INVALID_CREDENTIALS"
        const val CODE_EMAIL_TAKEN = "EMAIL_TAKEN"
        const val CODE_RATE_LIMITED = "RATE_LIMITED"
        const val CODE_VALIDATION = "VALIDATION_ERROR"
        const val CODE_SALT_CHANGED = "SALT_CHANGED"
        const val CODE_INTERNAL = "INTERNAL_ERROR"
    }
}
