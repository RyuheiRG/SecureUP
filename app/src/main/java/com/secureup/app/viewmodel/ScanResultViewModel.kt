package com.secureup.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.secureup.app.data.repository.SessionManager
import com.secureup.app.di.AppGraph
import com.secureup.app.domain.model.ScanRecord
import com.secureup.app.domain.model.ScanVerdict
import com.secureup.app.domain.repository.QrCheckOutcome
import com.secureup.app.domain.repository.QrCheckRepository
import com.secureup.app.domain.repository.ScanHistoryRepository
import com.secureup.app.domain.security.UrlRiskReason
import com.secureup.app.domain.security.UrlAnalyzer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Estado de la verificación remota que se muestra en la pantalla de resultado. */
enum class RemoteCheckStatus {
    /** Consultando el backend. */
    CHECKING,

    /** Google Safe Browsing respondió (seguro o peligroso). */
    VERIFIED,

    /** No hubo verificación: se conserva el veredicto local. */
    UNAVAILABLE,

    /** Límite de consultas (429). */
    RATE_LIMITED,

    /** Token vencido o inválido; la sesión ya se limpió. */
    UNAUTHORIZED,
}

data class ScanResultUiState(
    val url: String,
    val verdict: ScanVerdict,
    val reasons: List<UrlRiskReason>,
    val threats: List<String> = emptyList(),
    val isChecking: Boolean = false,
    val remoteStatus: RemoteCheckStatus = RemoteCheckStatus.CHECKING,
    val retryAfterSeconds: Long? = null,
)

/**
 * ViewModel de la pantalla de resultado.
 *
 * Combina el análisis local (`UrlAnalyzer`) con la verificación remota
 * (`POST /api/qr-check`) y guarda en Room **una sola vez** el veredicto final.
 *
 * Reglas de combinación:
 * - remoto `DANGEROUS` → `DANGEROUS` (una amenaza conocida gana a cualquier
 *   análisis local);
 * - local `DANGEROUS` → `DANGEROUS`;
 * - local `SUSPICIOUS` → `SUSPICIOUS`;
 * - remoto `SAFE` y local `SAFE` → `SAFE`;
 * - remoto no disponible → veredicto local y aviso de que no se pudo verificar.
 *
 * [saveToHistory] es `true` cuando se llega desde el escáner y `false` cuando se
 * abre un registro antiguo desde el historial, para no duplicar filas.
 */
class ScanResultViewModel(
    url: String,
    private val saveToHistory: Boolean,
    private val qrCheckRepository: QrCheckRepository,
    private val scanHistoryRepository: ScanHistoryRepository,
    private val sessionManager: SessionManager,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val analysisDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val localAnalysis = UrlAnalyzer.analyze(url)

    private val _uiState = MutableStateFlow(
        ScanResultUiState(
            url = localAnalysis.url,
            verdict = localAnalysis.verdict,
            reasons = localAnalysis.reasons,
            isChecking = true,
            remoteStatus = RemoteCheckStatus.CHECKING,
        )
    )
    val uiState: StateFlow<ScanResultUiState> = _uiState.asStateFlow()

    /** Evita insertar dos veces aunque el ViewModel se recree sin salir del destino. */
    private var historySaved = false

    init {
        checkRemote()
    }

    private fun checkRemote() {
        viewModelScope.launch(ioDispatcher) {
            // Sin sesión no tiene sentido llamar al backend: no hay JWT que enviar.
            val outcome = if (!sessionManager.isAuthenticated) {
                QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.UNAUTHORIZED)
            } else {
                qrCheckRepository.check(localAnalysis.url)
            }

            val finalVerdict = combine(localAnalysis.verdict, outcome)
            _uiState.update { current ->
                current.copy(
                    verdict = finalVerdict,
                    threats = (outcome as? QrCheckOutcome.Checked)?.threats.orEmpty(),
                    isChecking = false,
                    remoteStatus = outcome.toRemoteStatus(),
                    retryAfterSeconds = (outcome as? QrCheckOutcome.Unavailable)?.retryAfterSeconds,
                )
            }

            persistFinalVerdict(finalVerdict)
        }
    }

    private suspend fun persistFinalVerdict(verdict: ScanVerdict) {
        if (!saveToHistory || historySaved) return
        historySaved = true
        runCatching {
            scanHistoryRepository.add(
                ScanRecord(
                    url = localAnalysis.url,
                    verdict = verdict,
                    scannedAt = nowMillis(),
                )
            )
        }
        // Un fallo al guardar no debe impedir mostrar el resultado al usuario.
    }

    companion object {

        private fun combine(local: ScanVerdict, outcome: QrCheckOutcome): ScanVerdict = when {
            outcome is QrCheckOutcome.Checked && outcome.dangerous -> ScanVerdict.DANGEROUS
            local == ScanVerdict.DANGEROUS -> ScanVerdict.DANGEROUS
            local == ScanVerdict.SUSPICIOUS -> ScanVerdict.SUSPICIOUS
            else -> ScanVerdict.SAFE
        }

        private fun QrCheckOutcome.toRemoteStatus(): RemoteCheckStatus = when (this) {
            is QrCheckOutcome.Checked -> RemoteCheckStatus.VERIFIED
            is QrCheckOutcome.Unavailable -> when (reason) {
                QrCheckOutcome.Reason.RATE_LIMITED -> RemoteCheckStatus.RATE_LIMITED
                QrCheckOutcome.Reason.UNAUTHORIZED -> RemoteCheckStatus.UNAUTHORIZED
                QrCheckOutcome.Reason.UPSTREAM,
                QrCheckOutcome.Reason.NETWORK,
                -> RemoteCheckStatus.UNAVAILABLE
            }
        }

        fun factory(url: String, saveToHistory: Boolean): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return ScanResultViewModel(
                        url = url,
                        saveToHistory = saveToHistory,
                        qrCheckRepository = AppGraph.container.qrCheckRepository,
                        scanHistoryRepository = AppGraph.container.scanHistoryRepository,
                        sessionManager = AppGraph.container.sessionManager,
                    ) as T
                }
            }
    }
}
