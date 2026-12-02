package com.secureup.app.data.repository

import com.secureup.app.data.local.ScanHistoryDao
import com.secureup.app.data.local.ScanHistoryEntity
import com.secureup.app.domain.model.ScanRecord
import com.secureup.app.domain.model.ScanVerdict
import com.secureup.app.domain.repository.ScanHistoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest

/**
 * Implementación de Room del historial de escaneos, **aislada por cuenta**.
 *
 * El repositorio es el único punto que conoce el `userId`: el dominio y los
 * ViewModel siguen trabajando con `ScanRecord` sin saber de sesiones.
 */
class RoomScanHistoryRepository(
    private val dao: ScanHistoryDao,
    private val sessionManager: SessionManager,
) : ScanHistoryRepository {

    /**
     * Observa el historial del usuario con sesión activa.
     *
     * Cuando cambia la sesión (login, logout o expiración) se deja de observar
     * la cuenta anterior y se empieza con la nueva, así la pantalla nunca
     * muestra escaneos de otra persona. Sin sesión, el historial está vacío.
     */
    override fun observeAll(): Flow<List<ScanRecord>> = channelFlow {
        sessionManager.currentUser.collectLatest { user ->
            if (user == null) {
                send(emptyList())
            } else {
                dao.observeAll(user.id).collect { entities ->
                    send(entities.map { it.toDomain() })
                }
            }
        }
    }

    override suspend fun add(record: ScanRecord): Long {
        // Guardar sin sesión dejaría filas sin dueño; el ViewModel ya envuelve
        // la llamada en runCatching para no romper la pantalla de resultado.
        val userId = checkNotNull(sessionManager.currentUser.value?.id) {
            "No hay sesión activa para guardar el escaneo"
        }
        return dao.insert(record.toEntity(userId))
    }

    override suspend fun clear() {
        val userId = sessionManager.currentUser.value?.id ?: return
        dao.clear(userId)
    }

    private fun ScanHistoryEntity.toDomain(): ScanRecord = ScanRecord(
        id = id,
        url = url,
        verdict = runCatching { ScanVerdict.valueOf(verdict) }.getOrDefault(ScanVerdict.SUSPICIOUS),
        scannedAt = scannedAt,
    )

    private fun ScanRecord.toEntity(userId: String): ScanHistoryEntity = ScanHistoryEntity(
        id = id,
        userId = userId,
        url = url,
        verdict = verdict.name,
        scannedAt = scannedAt,
    )
}
