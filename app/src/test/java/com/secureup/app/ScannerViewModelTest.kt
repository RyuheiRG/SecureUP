package com.secureup.app

import com.secureup.app.viewmodel.ScannerViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/**
 * Regresión: un solo escaneo navegaba varias veces al resultado porque la
 * cámara entrega el mismo QR en fotogramas consecutivos, incluso después de
 * navegar. El escáner solo analiza y navega; el historial lo guarda
 * `ScanResultViewModel`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ScannerViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(dispatcher)

    private var nowMillis = 0L

    private val viewModel = ScannerViewModel(
        qrImageReader = { null },
        ioDispatcher = dispatcher,
        analysisDispatcher = dispatcher,
        nowMillis = { nowMillis },
    )

    @Test
    fun duplicateDetectionsWhileAnalyzing_navigateOnlyOnce() = runTest(dispatcher) {
        viewModel.onQrDetected(URL)
        viewModel.onQrDetected(URL)
        advanceUntilIdle()

        assertEquals(URL, viewModel.uiState.value.detectedUrl)
    }

    @Test
    fun sameQrRightAfterDetectionIsConsumed_doesNotNavigateAgain() = runTest(dispatcher) {
        viewModel.onQrDetected(URL)
        advanceUntilIdle()
        viewModel.consumeDetection()

        // Fotogramas extra durante la transición a la pantalla de resultado.
        viewModel.onQrDetected(URL)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.detectedUrl)
    }

    @Test
    fun differentQrAfterDetectionIsConsumed_navigatesAgain() = runTest(dispatcher) {
        viewModel.onQrDetected(URL)
        advanceUntilIdle()
        viewModel.consumeDetection()

        viewModel.onQrDetected("https://otro.example")
        advanceUntilIdle()

        assertEquals("https://otro.example", viewModel.uiState.value.detectedUrl)
    }

    @Test
    fun sameQrAfterDedupeWindow_navigatesAgain() = runTest(dispatcher) {
        viewModel.onQrDetected(URL)
        advanceUntilIdle()
        viewModel.consumeDetection()

        nowMillis += 2_000
        viewModel.onQrDetected(URL)
        advanceUntilIdle()

        assertEquals(URL, viewModel.uiState.value.detectedUrl)
    }

    private companion object {
        const val URL = "https://example.com"
    }
}
