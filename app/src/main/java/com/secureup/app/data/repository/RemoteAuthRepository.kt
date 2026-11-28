package com.secureup.app.data.repository

import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.secureup.app.data.crypto.CryptoException
import com.secureup.app.data.crypto.CryptoManager
import com.secureup.app.data.crypto.DerivedKeys
import com.secureup.app.data.crypto.KdfParams
import com.secureup.app.data.remote.ApiErrorResponse
import com.secureup.app.data.remote.AuthApi
import com.secureup.app.data.remote.AuthResponse
import com.secureup.app.data.remote.LoginRequest
import com.secureup.app.data.remote.RegisterRequest
import com.secureup.app.domain.model.User
import com.secureup.app.domain.repository.AuthRepository
import com.secureup.app.domain.repository.AuthResult
import java.io.IOException
import java.util.Base64
import javax.crypto.SecretKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.Response

/**
 * Autenticación real contra el backend SecureUP.
 *
 * Flujo de login:
 * 1. `GET /api/auth/salt` con el correo.
 * 2. Deriva `authHash` y `vaultKey` en el dispositivo con [CryptoManager].
 * 3. Envía solo `authHash` (base64) a `POST /api/auth/login`.
 * 4. Guarda el JWT y la `vaultKey` en memoria mediante `SessionManager`.
 *
 * La contraseña maestra nunca sale del dispositivo. El `authHash` se borra del
 * arreglo en cuanto se convierte a base64, y la `vaultKey` solo vive en RAM.
 */
class RemoteAuthRepository(
    private val api: AuthApi,
    private val cryptoManager: CryptoManager = CryptoManager(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val gson: Gson = Gson(),
) : AuthRepository {

    override suspend fun login(email: String, password: String): AuthResult =
        withContext(ioDispatcher) {
            val salt = when (val result = fetchSalt(email)) {
                is SaltResult.Failed -> return@withContext AuthResult.Failure(result.reason)
                is SaltResult.Ready -> result
            }

            val keys = deriveKeys(password, salt.salt, salt.params)
                ?: return@withContext AuthResult.Failure(CRYPTO_ERROR)

            val authHash = encodeAndClear(keys.authHash)
            val response = try {
                api.login(LoginRequest(email = email, authHash = authHash))
            } catch (e: IOException) {
                return@withContext AuthResult.Failure(NETWORK_ERROR)
            } catch (e: JsonParseException) {
                return@withContext AuthResult.Failure(INVALID_RESPONSE)
            }

            toAuthResult(response, keys.vaultKey)
        }

    override suspend fun register(email: String, password: String): AuthResult =
        withContext(ioDispatcher) {
            val salt = when (val result = fetchSalt(email)) {
                is SaltResult.Failed -> return@withContext AuthResult.Failure(result.reason)
                is SaltResult.Ready -> result
            }

            val keys = deriveKeys(password, salt.salt, salt.params)
                ?: return@withContext AuthResult.Failure(CRYPTO_ERROR)

            val authHash = encodeAndClear(keys.authHash)
            val response = try {
                api.register(
                    RegisterRequest(
                        email = email,
                        authHash = authHash,
                        kdfSalt = Base64.getEncoder().encodeToString(salt.salt),
                        kdfVersion = salt.params.version,
                        kdfIterations = salt.params.iterations,
                    )
                )
            } catch (e: IOException) {
                return@withContext AuthResult.Failure(NETWORK_ERROR)
            } catch (e: JsonParseException) {
                return@withContext AuthResult.Failure(INVALID_RESPONSE)
            }

            toAuthResult(response, keys.vaultKey)
        }

    /**
     * Pide el salt y valida que el cuerpo tenga los tres campos y que el salt
     * decodifique a exactamente 16 bytes.
     */
    private suspend fun fetchSalt(email: String): SaltResult {
        val response = try {
            api.getSalt(email)
        } catch (e: IOException) {
            return SaltResult.Failed(NETWORK_ERROR)
        } catch (e: JsonParseException) {
            return SaltResult.Failed(INVALID_RESPONSE)
        }

        if (!response.isSuccessful) {
            return SaltResult.Failed(errorCode(response) ?: httpError(response.code()))
        }

        val body = response.body() ?: return SaltResult.Failed(INVALID_RESPONSE)
        val version = body.kdfVersion ?: return SaltResult.Failed(INVALID_RESPONSE)
        val iterations = body.kdfIterations ?: return SaltResult.Failed(INVALID_RESPONSE)
        val salt = decodeSalt(body.salt) ?: return SaltResult.Failed(INVALID_RESPONSE)

        return SaltResult.Ready(salt = salt, params = KdfParams(version, iterations))
    }

    /**
     * Deriva las claves y borra la copia mutable de la contraseña pase lo que
     * pase. [CryptoManager] rechaza versiones o iteraciones no permitidas.
     */
    private fun deriveKeys(password: String, salt: ByteArray, params: KdfParams): DerivedKeys? {
        val passwordChars = password.toCharArray()
        return try {
            cryptoManager.deriveKeys(passwordChars, salt, params)
        } catch (e: IllegalArgumentException) {
            null
        } catch (e: CryptoException) {
            null
        } finally {
            passwordChars.fill('\u0000')
        }
    }

    /** Convierte el hash a base64 y borra el arreglo original. */
    private fun encodeAndClear(authHash: ByteArray): String =
        try {
            Base64.getEncoder().encodeToString(authHash)
        } finally {
            authHash.fill(0)
        }

    private fun decodeSalt(encoded: String?): ByteArray? {
        if (encoded.isNullOrBlank()) return null
        return try {
            val salt = Base64.getDecoder().decode(encoded)
            if (salt.size != CryptoManager.SALT_SIZE) {
                salt.fill(0)
                null
            } else {
                salt
            }
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    /**
     * Valida el cuerpo de éxito antes de crear la sesión. Un `access_token`
     * vacío, un `token_type` distinto de `Bearer` o un usuario incompleto se
     * tratan como respuesta inválida.
     */
    private fun toAuthResult(response: Response<AuthResponse>, vaultKey: SecretKey): AuthResult {
        if (!response.isSuccessful) {
            return AuthResult.Failure(errorCode(response) ?: httpError(response.code()))
        }

        val body = response.body() ?: return AuthResult.Failure(INVALID_RESPONSE)
        val accessToken = body.accessToken
        val expiresIn = body.expiresIn
        val user = body.user
        if (accessToken.isNullOrBlank() ||
            expiresIn == null || expiresIn <= 0L ||
            user == null ||
            !"Bearer".equals(body.tokenType, ignoreCase = true)
        ) {
            return AuthResult.Failure(INVALID_RESPONSE)
        }

        val userId = user.id
        val userEmail = user.email
        if (userId.isNullOrBlank() || userEmail.isNullOrBlank()) {
            return AuthResult.Failure(INVALID_RESPONSE)
        }

        return AuthResult.Success(
            user = User(id = userId, email = userEmail),
            accessToken = accessToken,
            vaultKey = vaultKey,
            expiresInSeconds = expiresIn,
        )
    }

    /**
     * Lee solo `error.code` del cuerpo de error. Nunca se guarda ni se muestra
     * `error.message`: puede contener detalles internos del servidor.
     */
    private fun errorCode(response: Response<*>): String? {
        val errorBody = response.errorBody() ?: return null
        return try {
            val text = errorBody.string()
            if (text.isBlank()) {
                null
            } else {
                gson.fromJson(text, ApiErrorResponse::class.java)
                    ?.error
                    ?.code
                    ?.takeIf { it.isNotBlank() }
            }
        } catch (e: IOException) {
            null
        } catch (e: JsonParseException) {
            null
        } finally {
            errorBody.close()
        }
    }

    /** Código estable cuando el backend no devuelve un JSON de error válido. */
    private fun httpError(statusCode: Int): String = when {
        statusCode == 400 -> VALIDATION_ERROR
        statusCode == 401 -> INVALID_CREDENTIALS
        statusCode == 409 -> CONFLICT
        statusCode == 429 -> RATE_LIMITED
        statusCode in 500..599 -> SERVER_ERROR
        else -> HTTP_ERROR
    }

    private sealed interface SaltResult {
        class Ready(val salt: ByteArray, val params: KdfParams) : SaltResult
        class Failed(val reason: String) : SaltResult
    }

    private companion object {
        const val NETWORK_ERROR = "NETWORK"
        const val INVALID_RESPONSE = "INVALID_RESPONSE"
        const val CRYPTO_ERROR = "CRYPTO_ERROR"
        const val VALIDATION_ERROR = "VALIDATION_ERROR"
        const val INVALID_CREDENTIALS = "INVALID_CREDENTIALS"
        const val CONFLICT = "CONFLICT"
        const val RATE_LIMITED = "RATE_LIMITED"
        const val SERVER_ERROR = "SERVER_ERROR"
        const val HTTP_ERROR = "HTTP_ERROR"
    }
}
