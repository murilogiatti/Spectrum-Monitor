package com.example.data.repository

import com.example.data.db.BenchmarkResultEntity
import com.example.data.db.BluetoothSnapshotEntity
import com.example.data.db.MonitoringSessionEntity
import com.example.data.db.SessionEventEntity
import com.example.data.db.SpectrumDao
import com.example.data.db.WifiSnapshotEntity
import kotlinx.coroutines.flow.Flow

class SpectrumRepository(private val dao: SpectrumDao) {

    // --- Benchmarks ---
    val allBenchmarks: Flow<List<BenchmarkResultEntity>> = dao.observeAllBenchmarks()

    suspend fun saveBenchmark(entity: BenchmarkResultEntity): Long = dao.insertBenchmark(entity)

    suspend fun deleteBenchmark(id: Long) = dao.deleteBenchmark(id)

    suspend fun clearAllBenchmarks() = dao.deleteAllBenchmarks()

    // --- Monitoring Sessions ---
    val allSessions: Flow<List<MonitoringSessionEntity>> = dao.observeAllSessions()

    suspend fun startSession(name: String, environmentTag: String = ""): Long {
        val now = System.currentTimeMillis()
        return dao.insertSession(
            MonitoringSessionEntity(
                name = name,
                environmentTag = environmentTag,
                startTimeMs = now
            )
        )
    }

    suspend fun insertSession(session: MonitoringSessionEntity): Long = dao.insertSession(session)

    suspend fun updateSession(session: MonitoringSessionEntity) = dao.updateSession(session)

    suspend fun getSession(sessionId: Long): MonitoringSessionEntity? = dao.getSessionById(sessionId)

    suspend fun finishSession(sessionId: Long) {
        val existing = dao.getSessionById(sessionId) ?: return
        val endMs = System.currentTimeMillis()
        val wifiCount = dao.getWifiSnapshotsForSession(sessionId).size
        val btCount = dao.getBluetoothSnapshotsForSession(sessionId).size
        val eventCount = dao.getEventsForSession(sessionId).size
        dao.finishSession(
            id = sessionId,
            endTimeMs = endMs,
            durationMs = (endMs - existing.startTimeMs).coerceAtLeast(0L),
            wifiCount = wifiCount,
            btCount = btCount,
            eventCount = eventCount
        )
    }

    suspend fun deleteSession(sessionId: Long) {
        dao.deleteWifiSnapshotsForSession(sessionId)
        dao.deleteBluetoothSnapshotsForSession(sessionId)
        dao.deleteEventsForSession(sessionId)
        dao.deleteSession(sessionId)
    }

    // --- Snapshots & Events ---
    suspend fun saveWifiSnapshots(snapshots: List<WifiSnapshotEntity>) {
        if (snapshots.isNotEmpty()) dao.insertWifiSnapshots(snapshots)
    }

    suspend fun getWifiSnapshots(sessionId: Long): List<WifiSnapshotEntity> =
        dao.getWifiSnapshotsForSession(sessionId)

    fun observeWifiSnapshots(sessionId: Long): Flow<List<WifiSnapshotEntity>> =
        dao.observeWifiSnapshotsForSession(sessionId)

    suspend fun saveBluetoothSnapshots(snapshots: List<BluetoothSnapshotEntity>) {
        if (snapshots.isNotEmpty()) dao.insertBluetoothSnapshots(snapshots)
    }

    suspend fun getBluetoothSnapshots(sessionId: Long): List<BluetoothSnapshotEntity> =
        dao.getBluetoothSnapshotsForSession(sessionId)

    fun observeBluetoothSnapshots(sessionId: Long): Flow<List<BluetoothSnapshotEntity>> =
        dao.observeBluetoothSnapshotsForSession(sessionId)

    suspend fun saveSessionEvent(event: SessionEventEntity): Long = dao.insertSessionEvent(event)

    suspend fun saveSessionEvents(events: List<SessionEventEntity>) {
        if (events.isNotEmpty()) dao.insertSessionEvents(events)
    }

    suspend fun getSessionEvents(sessionId: Long): List<SessionEventEntity> =
        dao.getEventsForSession(sessionId)

    fun observeSessionEvents(sessionId: Long): Flow<List<SessionEventEntity>> =
        dao.observeEventsForSession(sessionId)

    suspend fun computeSessionAnalytics(sessionId: Long): SessionAnalytics? {
        val session = dao.getSessionById(sessionId) ?: return null
        val wifi = dao.getWifiSnapshotsForSession(sessionId)
        val bt = dao.getBluetoothSnapshotsForSession(sessionId)
        val events = dao.getEventsForSession(sessionId)
        return SessionAnalytics.calculate(session, wifi, bt, events)
    }
}
