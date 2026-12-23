package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SpectrumDao {

    // Monitoring Sessions
    @Query("SELECT * FROM monitoring_sessions ORDER BY startTimeMs DESC")
    fun observeAllSessions(): Flow<List<MonitoringSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: MonitoringSessionEntity): Long

    @Query("UPDATE monitoring_sessions SET endTimeMs = :endTimeMs, isActive = 0 WHERE id = :sessionId")
    suspend fun finishSession(sessionId: Long, endTimeMs: Long)

    @Query("DELETE FROM monitoring_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: Long)

    @Query("DELETE FROM monitoring_sessions")
    suspend fun deleteAllSessions()

    // Wi-Fi Observations
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWifiObservations(observations: List<WifiObservationEntity>)

    @Query("SELECT * FROM wifi_observations WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    suspend fun getWifiObservationsForSession(sessionId: Long): List<WifiObservationEntity>

    @Query("SELECT * FROM wifi_observations WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    fun observeWifiObservationsForSession(sessionId: Long): Flow<List<WifiObservationEntity>>

    // Bluetooth Observations
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBluetoothObservations(observations: List<BluetoothObservationEntity>)

    @Query("SELECT * FROM bluetooth_observations WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    suspend fun getBluetoothObservationsForSession(sessionId: Long): List<BluetoothObservationEntity>

    @Query("SELECT * FROM bluetooth_observations WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    fun observeBluetoothObservationsForSession(sessionId: Long): Flow<List<BluetoothObservationEntity>>

    // Benchmarks
    @Query("SELECT * FROM benchmark_results ORDER BY timestampMs DESC")
    fun observeAllBenchmarks(): Flow<List<BenchmarkResultEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBenchmark(result: BenchmarkResultEntity): Long

    @Query("DELETE FROM benchmark_results WHERE id = :id")
    suspend fun deleteBenchmark(id: Long)

    @Query("DELETE FROM benchmark_results")
    suspend fun deleteAllBenchmarks()
}
