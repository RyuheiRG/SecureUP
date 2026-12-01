package com.secureup.app.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.secureup.app.R
import com.secureup.app.data.scanner.QrImageReader
import com.secureup.app.di.AppGraph
import com.secureup.app.domain.security.UrlAnalyzer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ScannerUiState(
    val isAnalyzing: Boolean = false,
    val errorRes: Int? = null,
    /** URL ya analizada localmente; dispara la navegación al resultado. */
    val detectedUrl: String? = null,
)

/**
 * ViewModel del escáner QR.
 *
 * Solo analiza la URL en el dispositivo (`UrlAnalyzer`) y navega al resultado.
 * No guarda en Room ni consulta la red: la verificación remota y el guardado
 * del veredicto final viven en `ScanResultViewModel`, para no registrar dos
 * veces el mismo escaneo ni guardar un veredicto provisional.
 */
class ScannerViewModel(
    private val qrImageReader: QrImageReader,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val analysisDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ScannerUiState())
    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()

    /** Última detección aceptada, para descartar ráfagas del mismo fotograma. */
    private var lastDetectedRaw: String? = null
    private var lastDetectedAtMillis: Long = 0L

    fun onQrDetected(rawValue: String) {
        analyze(rawValue)
    }

    fun onImageSelected(uri: Uri) {
        if (_uiState.value.isAnalyzing) return
        _uiState.update { it.copy(isAnalyzing = true, errorRes = null) }
        viewModelScope.launch(ioDispatcher) {
            val rawValue = qrImageReader.read(uri)
            if (rawValue.isNullOrBlank()) {
                _uiState.update {
                    it.copy(isAnalyzing = false, errorRes = R.string.scanner_error_no_qr)
                }
                return@launch
            }
            analyzeInternal(rawValue)
        }
    }

    private fun analyze(rawValue: String) {
        val state = _uiState.value
        if (state.isAnalyzing || state.detectedUrl != null) return

        // La cámara entrega el mismo QR en varios fotogramas seguidos (y sigue
        // entregándolos durante la transición a la pantalla de resultado). Sin
        // esta ventana, el mismo escaneo navegaría dos veces.
        val now = nowMillis()
        if (rawValue == lastDetectedRaw && now - lastDetectedAtMillis < DETECTION_DEDUPE_WINDOW_MS) {
            return
        }
        lastDetectedRaw = rawValue
        lastDetectedAtMillis = now

        _uiState.update { it.copy(isAnalyzing = true, errorRes = null) }
        viewModelScope.launch(ioDispatcher) {
            analyzeInternal(rawValue)
        }
    }

    private suspend fun analyzeInternal(rawValue: String) {
        val analysis = withContext(analysisDispatcher) { UrlAnalyzer.analyze(rawValue) }
        _uiState.update {
            it.copy(isAnalyzing = false, detectedUrl = analysis.url)
        }
    }

    /** Tras navegar hay que limpiar la URL para no volver a navegar al recomponer. */
    fun consumeDetection() {
        _uiState.update { it.copy(detectedUrl = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorRes = null) }
    }

    class Factory(
        private val reader: QrImageReader = AppGraph.container.qrCodeReader,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ScannerViewModel(reader) as T
        }
    }

    private companion object {
        /** Ventana para descartar detecciones repetidas del mismo QR. */
        const val DETECTION_DEDUPE_WINDOW_MS = 1_500L
    }
}
