package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        MonitoringSessionEntity::class,
        WifiObservationEntity::class,
        BluetoothObservationEntity::class,
        BenchmarkResultEntity::class
    ],
    version = 1,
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
                ).build().also { INSTANCE = it }
            }
        }
    }
}
