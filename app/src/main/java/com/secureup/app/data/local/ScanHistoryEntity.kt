package com.secureup.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Fila del historial de escaneos QR.
 *
 * `userId` es el UUID del usuario autenticado (el `sub` del JWT). El historial
 * es local y **por cuenta**: dos personas que inicien sesión en el mismo
 * teléfono no ven los escaneos de la otra.
 *
 * `verdict` se guarda como texto (`SAFE`, `SUSPICIOUS`, `DANGEROUS`) para que la
 * base siga siendo legible si mañana cambia el orden del enum.
 */
@Entity(
    tableName = "scan_history",
    indices = [Index(value = ["userId", "scannedAt"])],
)
data class ScanHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: String,
    val url: String,
    val verdict: String,
    val scannedAt: Long,
)
