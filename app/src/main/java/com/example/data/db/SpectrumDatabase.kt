package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

internal val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL("ALTER TABLE monitoring_sessions ADD COLUMN configuredDurationMin INTEGER NOT NULL DEFAULT 15")
        database.execSQL("ALTER TABLE monitoring_sessions ADD COLUMN backgroundMonitoring INTEGER NOT NULL DEFAULT 0")
        database.execSQL("ALTER TABLE monitoring_sessions ADD COLUMN anonymizeMacs INTEGER NOT NULL DEFAULT 0")
        database.execSQL("ALTER TABLE monitoring_sessions ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
    }
}

@Database(
    entities = [
        BenchmarkResultEntity::class,
        MonitoringSessionEntity::class,
        WifiSnapshotEntity::class,
        BluetoothSnapshotEntity::class,
        SessionEventEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class SpectrumDatabase : RoomDatabase() {
    abstract fun spectrumDao(): SpectrumDao

    companion object {
        @Volatile
        private var INSTANCE: SpectrumDatabase? = null

        fun getInstance(context: Context): SpectrumDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SpectrumDatabase::class.java,
                    "spectrum_monitor_local.db"
                )
                    .addMigrations(MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
