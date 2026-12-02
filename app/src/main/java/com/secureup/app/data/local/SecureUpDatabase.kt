package com.secureup.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Base de datos local de SecureUP.
 *
 * Solo contiene el historial de escaneos QR. La bóveda de credenciales quedó
 * fuera del alcance de esta entrega; si se añade, tendrá su propia entidad y su
 * migración.
 */
@Database(
    entities = [ScanHistoryEntity::class],
    version = 2,
    exportSchema = true,
)
abstract class SecureUpDatabase : RoomDatabase() {

    abstract fun scanHistoryDao(): ScanHistoryDao

    companion object {
        private const val DATABASE_NAME = "secureup.db"

        /**
         * v1 → v2: el historial pasa a ser por cuenta.
         *
         * Se recrea la tabla en lugar de usar `ALTER TABLE ... ADD COLUMN` con
         * `DEFAULT ''`: Room compara los valores por defecto al validar el
         * esquema y una columna con default distinto haría fallar la apertura
         * de la base. Las filas anteriores no tienen dueño conocido, así que no
         * se copian: dejarlas invisibles seguiría guardando URLs de sesiones
         * anteriores en el dispositivo.
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE scan_history_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        userId TEXT NOT NULL,
                        url TEXT NOT NULL,
                        verdict TEXT NOT NULL,
                        scannedAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE scan_history")
                db.execSQL("ALTER TABLE scan_history_new RENAME TO scan_history")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_scan_history_userId_scannedAt " +
                        "ON scan_history (userId, scannedAt)",
                )
            }
        }

        @Volatile
        private var instance: SecureUpDatabase? = null

        fun getInstance(context: Context): SecureUpDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SecureUpDatabase::class.java,
                    DATABASE_NAME,
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
