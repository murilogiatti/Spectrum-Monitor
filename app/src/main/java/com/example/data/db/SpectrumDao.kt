package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SpectrumDao {

    // --- Benchmarks ---
    @Query("SELECT * FROM benchmark_results ORDER BY timestampMs DESC")
    fun observeAllBenchmarks(): Flow<List<BenchmarkResultEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBenchmark(result: BenchmarkResultEntity): Long

    @Query("DELETE FROM benchmark_results WHERE id = :id")
    suspend fun deleteBenchmark(id: Long)

    @Query("DELETE FROM benchmark_results")
    suspend fun deleteAllBenchmarks()

    // --- Monitoring Sessions ---
    @Query("SELECT * FROM monitoring_sessions ORDER BY startTimeMs DESC")
    fun observeAllSessions(): Flow<List<MonitoringSessionEntity>>

    @Query("SELECT * FROM monitoring_sessions WHERE id = :id LIMIT 1")
    suspend fun getSessionById(id: Long): MonitoringSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: MonitoringSessionEntity): Long

    @Update
    suspend fun updateSession(session: MonitoringSessionEntity)

    @Query(
        """
        UPDATE monitoring_sessions
        SET endTimeMs = :endTimeMs,
            durationMs = :durationMs,
            wifiCount = :wifiCount,
            btCount = :btCount,
            eventCount = :eventCount
        WHERE id = :id
        """
    )
    suspend fun finishSession(
        id: Long,
        endTimeMs: Long,
        durationMs: Long,
        wifiCount: Int,
        btCount: Int,
        eventCount: Int
    )

    @Query("DELETE FROM monitoring_sessions WHERE id = :id")
    suspend fun deleteSession(id: Long)

    // --- Wi-Fi Snapshots ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWifiSnapshots(snapshots: List<WifiSnapshotEntity>)

    @Query("SELECT * FROM wifi_snapshots WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    suspend fun getWifiSnapshotsForSession(sessionId: Long): List<WifiSnapshotEntity>

    @Query("SELECT * FROM wifi_snapshots WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    fun observeWifiSnapshotsForSession(sessionId: Long): Flow<List<WifiSnapshotEntity>>

    @Query("DELETE FROM wifi_snapshots WHERE sessionId = :sessionId")
    suspend fun deleteWifiSnapshotsForSession(sessionId: Long)

    // --- Bluetooth Snapshots ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBluetoothSnapshots(snapshots: List<BluetoothSnapshotEntity>)

    @Query("SELECT * FROM bluetooth_snapshots WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    suspend fun getBluetoothSnapshotsForSession(sessionId: Long): List<BluetoothSnapshotEntity>

    @Query("SELECT * FROM bluetooth_snapshots WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    fun observeBluetoothSnapshotsForSession(sessionId: Long): Flow<List<BluetoothSnapshotEntity>>

    @Query("DELETE FROM bluetooth_snapshots WHERE sessionId = :sessionId")
    suspend fun deleteBluetoothSnapshotsForSession(sessionId: Long)

    // --- Session Events ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSessionEvent(event: SessionEventEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSessionEvents(events: List<SessionEventEntity>)

    @Query("SELECT * FROM session_events WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    suspend fun getEventsForSession(sessionId: Long): List<SessionEventEntity>

    @Query("SELECT * FROM session_events WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    fun observeEventsForSession(sessionId: Long): Flow<List<SessionEventEntity>>

    @Query("DELETE FROM session_events WHERE sessionId = :sessionId")
    suspend fun deleteEventsForSession(sessionId: Long)
}
