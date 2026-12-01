package com.secureup.app

import com.secureup.app.data.repository.SessionManager
import com.secureup.app.domain.model.ScanRecord
import com.secureup.app.domain.model.ScanVerdict
import com.secureup.app.domain.repository.QrCheckOutcome
import com.secureup.app.domain.repository.QrCheckRepository
import com.secureup.app.domain.repository.ScanHistoryRepository
import com.secureup.app.viewmodel.RemoteCheckStatus
import com.secureup.app.viewmodel.ScanResultViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Combinación del análisis local con la verificación remota y guardado único
 * del veredicto final en el historial.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ScanResultViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(dispatcher)

    private val qrRepository = FakeQrCheckRepository()
    private val historyRepository = RecordingScanHistoryRepository()
    private val sessionManager = SessionManager()
    private var nowMillis = 123L

    private fun viewModel(url: String, saveToHistory: Boolean = true): ScanResultViewModel {
        sessionManager.signIn(testSession())
        return ScanResultViewModel(
            url = url,
            saveToHistory = saveToHistory,
            qrCheckRepository = qrRepository,
            scanHistoryRepository = historyRepository,
            sessionManager = sessionManager,
            ioDispatcher = dispatcher,
            analysisDispatcher = dispatcher,
            nowMillis = { nowMillis },
        )
    }

    @Test
    fun remoteDangerousWinsOverLocalSafe_andSavesFinalVerdict() = runTest(dispatcher) {
        qrRepository.outcome = QrCheckOutcome.Checked(
            dangerous = true,
            threats = listOf("MALWARE"),
            cached = false,
        )

        val viewModel = viewModel("https://example.com/")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(ScanVerdict.DANGEROUS, state.verdict)
        assertEquals(listOf("MALWARE"), state.threats)
        assertEquals(RemoteCheckStatus.VERIFIED, state.remoteStatus)
        assertFalse(state.isChecking)

        assertEquals(1, historyRepository.records.size)
        assertEquals(ScanVerdict.DANGEROUS, historyRepository.records.single().verdict)
        assertEquals(nowMillis, historyRepository.records.single().scannedAt)
    }

    @Test
    fun localSuspiciousIsPreservedWhenRemoteSaysSafe() = runTest(dispatcher) {
        qrRepository.outcome = QrCheckOutcome.Checked(
            dangerous = false,
            threats = emptyList(),
            cached = false,
        )

        val viewModel = viewModel("http://example.com/")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(ScanVerdict.SUSPICIOUS, state.verdict)
        assertEquals(RemoteCheckStatus.VERIFIED, state.remoteStatus)
        assertEquals(ScanVerdict.SUSPICIOUS, historyRepository.records.single().verdict)
    }

    @Test
    fun upstreamUnavailable_keepsLocalVerdictAndFlagsUnverified() = runTest(dispatcher) {
        qrRepository.outcome = QrCheckOutcome.Unavailable(QrCheckOutcome.Reason.UPSTREAM)

        val viewModel = viewModel("https://example.com/")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(ScanVerdict.SAFE, state.verdict)
        assertEquals(RemoteCheckStatus.UNAVAILABLE, state.remoteStatus)
        assertTrue(state.threats.isEmpty())
    }

    @Test
    fun rateLimited_exposesRetryAfter() = runTest(dispatcher) {
        qrRepository.outcome = QrCheckOutcome.Unavailable(
            reason = QrCheckOutcome.Reason.RATE_LIMITED,
            retryAfterSeconds = 42,
        )

        val viewModel = viewModel("https://example.com/")
        advanceUntilIdle()

        assertEquals(RemoteCheckStatus.RATE_LIMITED, viewModel.uiState.value.remoteStatus)
        assertEquals(42L, viewModel.uiState.value.retryAfterSeconds)
    }

    @Test
    fun openedFromHistory_doesNotDuplicateRecord() = runTest(dispatcher) {
        qrRepository.outcome = QrCheckOutcome.Checked(
            dangerous = false,
            threats = emptyList(),
            cached = false,
        )

        val viewModel = viewModel("https://example.com/", saveToHistory = false)
        advanceUntilIdle()

        assertEquals(ScanVerdict.SAFE, viewModel.uiState.value.verdict)
        assertTrue(historyRepository.records.isEmpty())
    }

    @Test
    fun localDangerousIsNotDowngradedByRemoteSafe() = runTest(dispatcher) {
        qrRepository.outcome = QrCheckOutcome.Checked(
            dangerous = false,
            threats = emptyList(),
            cached = false,
        )

        val viewModel = viewModel("https://user:pass@example.com/")
        advanceUntilIdle()

        assertEquals(ScanVerdict.DANGEROUS, viewModel.uiState.value.verdict)
    }

    private class FakeQrCheckRepository : QrCheckRepository {
        var outcome: QrCheckOutcome =
            QrCheckOutcome.Checked(dangerous = false, threats = emptyList(), cached = false)

        override suspend fun check(url: String): QrCheckOutcome = outcome
    }

    private class RecordingScanHistoryRepository : ScanHistoryRepository {
        val records = mutableListOf<ScanRecord>()

        override fun observeAll(): Flow<List<ScanRecord>> = flowOf(records)

        override suspend fun add(record: ScanRecord): Long {
            records += record
            return records.size.toLong()
        }

        override suspend fun clear() {
            records.clear()
        }
    }
}
