package com.secureup.app.di

import android.content.Context
import com.secureup.app.BuildConfig
import com.secureup.app.data.crypto.CryptoManager
import com.secureup.app.data.export.ScanHistoryPdfWriter
import com.secureup.app.data.local.SecureUpDatabase
import com.secureup.app.data.remote.NetworkModule
import com.secureup.app.data.repository.HibpBreachRepository
import com.secureup.app.data.repository.RemoteAuthRepository
import com.secureup.app.data.repository.RemoteQrCheckRepository
import com.secureup.app.data.repository.RoomScanHistoryRepository
import com.secureup.app.data.repository.SessionManager
import com.secureup.app.data.scanner.QrCodeReader
import com.secureup.app.domain.repository.AuthRepository
import com.secureup.app.domain.repository.BreachRepository
import com.secureup.app.domain.repository.QrCheckRepository
import com.secureup.app.domain.repository.ScanHistoryRepository

/**
 * Contenedor de dependencias de la app (service locator).
 *
 * Se crea una sola vez en `SecureUpApplication` y los ViewModel reciben sus
 * dependencias por constructor. Así las pruebas pueden inyectar dobles sin
 * arrancar Android.
 */
class AppContainer(context: Context) {

    val sessionManager = SessionManager()

    private val cryptoManager = CryptoManager()

    val authRepository: AuthRepository = RemoteAuthRepository(
        api = NetworkModule.createAuthApi(BuildConfig.API_BASE_URL),
        cryptoManager = cryptoManager,
    )

    /** Verificación de URLs contra el backend; envía el JWT de la sesión. */
    val qrCheckRepository: QrCheckRepository = RemoteQrCheckRepository(
        api = NetworkModule.createQrCheckApi(
            baseUrl = BuildConfig.API_BASE_URL,
            sessionManager = sessionManager,
        ),
        sessionManager = sessionManager,
    )

    val breachRepository: BreachRepository =
        HibpBreachRepository(api = NetworkModule.createHibpApi())

    private val database = SecureUpDatabase.getInstance(context)

    val scanHistoryRepository: ScanHistoryRepository =
        RoomScanHistoryRepository(database.scanHistoryDao(), sessionManager)

    val qrCodeReader = QrCodeReader(context)

    val scanHistoryPdfWriter = ScanHistoryPdfWriter(context)
}
