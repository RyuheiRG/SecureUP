package com.secureup.app

import com.secureup.app.data.local.ScanHistoryDao
import com.secureup.app.data.local.ScanHistoryEntity
import com.secureup.app.data.repository.RoomScanHistoryRepository
import com.secureup.app.data.repository.SessionManager
import com.secureup.app.domain.model.ScanRecord
import com.secureup.app.domain.model.ScanVerdict
import com.secureup.app.domain.model.User
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas del aislamiento por cuenta del historial de escaneos.
 *
 * Usan un DAO falso en memoria: aquí se comprueba la lógica del repositorio
 * (qué usuario se usa al guardar y al observar), no el SQL de Room.
 */
class RoomScanHistoryRepositoryTest {

    private val session = SessionManager()
    private val dao = FakeScanHistoryDao()
    private val repository = RoomScanHistoryRepository(dao, session)

    @Test
    fun withoutSession_historyIsEmpty() = runTest {
        assertEquals(emptyList<ScanRecord>(), repository.observeAll().first())
    }

    @Test
    fun eachUserOnlySeesTheirOwnScans() = runTest {
        signIn("user-a")
        repository.add(record("https://a-uno.example", scannedAt = 1_000L))
        repository.add(record("https://a-dos.example", scannedAt = 2_000L))

        assertEquals(2, repository.observeAll().first().size)

        signIn("user-b")
        assertEquals(emptyList<ScanRecord>(), repository.observeAll().first())

        repository.add(record("https://b-uno.example"))
        assertEquals(listOf("https://b-uno.example"), repository.observeAll().first().map { it.url })

        // Al volver a la cuenta A siguen estando sus dos escaneos, sin el de B.
        signIn("user-a")
        assertEquals(
            listOf("https://a-dos.example", "https://a-uno.example"),
            repository.observeAll().first().map { it.url },
        )
    }

    @Test
    fun clearOnlyDeletesTheCurrentUsersScans() = runTest {
        signIn("user-a")
        repository.add(record("https://a.example"))
        repository.add(record("https://a-dos.example"))

        signIn("user-b")
        repository.add(record("https://b.example"))
        repository.clear()

        assertEquals(emptyList<ScanRecord>(), repository.observeAll().first())

        signIn("user-a")
        assertEquals(2, repository.observeAll().first().size)
    }

    @Test
    fun signOutHidesTheHistory() = runTest {
        signIn("user-a")
        repository.add(record("https://a.example"))
        assertEquals(1, repository.observeAll().first().size)

        session.signOut()

        assertEquals(emptyList<ScanRecord>(), repository.observeAll().first())
    }

    @Test
    fun addWithoutSessionDoesNotStoreAnything() = runTest {
        val result = runCatching { repository.add(record("https://nadie.example")) }

        assertTrue(result.isFailure)
        assertEquals(0, dao.totalRows())
    }

    private fun signIn(userId: String) {
        session.signIn(
            user = User(id = userId, email = "$userId@example.com"),
            accessToken = "jwt-$userId",
            vaultKey = SecretKeySpec(ByteArray(32), "AES"),
            expiresInSeconds = 1_800L,
        )
    }

    private fun record(url: String, scannedAt: Long = 1_000L): ScanRecord = ScanRecord(
        url = url,
        verdict = ScanVerdict.SAFE,
        scannedAt = scannedAt,
    )
}

/** DAO en memoria que imita el filtrado por `userId` de las consultas SQL. */
private class FakeScanHistoryDao : ScanHistoryDao {

    private val rows = MutableStateFlow<List<ScanHistoryEntity>>(emptyList())
    private var nextId = 1L

    override fun observeAll(userId: String): Flow<List<ScanHistoryEntity>> =
        rows.map { all ->
            // Igual que la consulta real: solo las filas del usuario, más nuevas primero.
            all.filter { it.userId == userId }.sortedByDescending { it.scannedAt }
        }

    override suspend fun insert(entity: ScanHistoryEntity): Long {
        val id = nextId++
        rows.value = rows.value + entity.copy(id = id)
        return id
    }

    override suspend fun clear(userId: String) {
        rows.value = rows.value.filterNot { it.userId == userId }
    }

    fun totalRows(): Int = rows.value.size
}
