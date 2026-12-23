package com.example.data.repository

import com.example.data.db.BenchmarkResultEntity
import com.example.data.db.BluetoothObservationEntity
import com.example.data.db.MonitoringSessionEntity
import com.example.data.db.SpectrumDao
import com.example.data.db.WifiObservationEntity
import com.example.domain.engine.WifiChannelMath
import com.example.domain.model.BluetoothDeviceInfo
import com.example.domain.model.WifiNetwork
import kotlinx.coroutines.flow.Flow

data class WifiDeviceSessionSummary(
    val bssid: String,
    val ssid: String,
    val manufacturer: String?,
    val band: String,
    val sampleCount: Int,
    val minRssi: Int,
    val maxRssi: Int,
    val avgRssi: Double,
    val channelsObserved: List<Int>,
    val widthsObserved: List<Int>,
    val firstSeenMs: Long,
    val lastSeenMs: Long
)

data class BluetoothDeviceSessionSummary(
    val address: String,
    val isRandomized: Boolean,
    val name: String?,
    val manufacturer: String?,
    val category: String,
    val technology: String,
    val sampleCount: Int,
    val minRssi: Int?,
    val maxRssi: Int?,
    val avgRssi: Double?,
    val firstSeenMs: Long,
    val lastSeenMs: Long
)

data class RangeEvent(
    val timestampMs: Long,
    val radioType: String, // "Wi-Fi" or "Bluetooth"
    val identifier: String,
    val label: String,
    val enteredRange: Boolean // true = entered reception range, false = exited reception range
)

data class SessionAnalytics(
    val session: MonitoringSessionEntity,
    val wifiSummaries: List<WifiDeviceSessionSummary>,
    val btSummaries: List<BluetoothDeviceSessionSummary>,
    val rangeEvents: List<RangeEvent>,
    val channelChangesCount: Int,
    val widthChangesCount: Int
)

class SpectrumRepository(private val dao: SpectrumDao) {

    val allSessions: Flow<List<MonitoringSessionEntity>> = dao.observeAllSessions()
    val allBenchmarks: Flow<List<BenchmarkResultEntity>> = dao.observeAllBenchmarks()

    suspend fun startSession(
        name: String,
        environmentTag: String,
        durationMin: Int,
        backgroundEnabled: Boolean
    ): Long {
        return dao.insertSession(
            MonitoringSessionEntity(
                name = name.ifBlank { "Sessão" },
                environmentTag = environmentTag.ifBlank { "Geral" },
                startTimeMs = System.currentTimeMillis(),
                configuredDurationMin = durationMin.coerceIn(1, 480),
                isActive = true,
                backgroundEnabled = backgroundEnabled
            )
        )
    }

    suspend fun finishSession(sessionId: Long) {
        dao.finishSession(sessionId, System.currentTimeMillis())
    }

    suspend fun deleteSession(sessionId: Long) {
        dao.deleteSession(sessionId)
    }

    suspend fun recordWifiSnapshot(sessionId: Long, networks: List<WifiNetwork>) {
        if (networks.isEmpty()) return
        val now = System.currentTimeMillis()
        val entities = networks.map { net ->
            WifiObservationEntity(
                sessionId = sessionId,
                bssid = net.bssid,
                ssid = net.ssid,
                manufacturer = net.manufacturer,
                band = net.band.label,
                frequencyMhz = net.frequencyMhz,
                primaryChannel = net.primaryChannel,
                centerChannel = net.centerChannel,
                channelWidthMhz = net.channelWidthMhz,
                rssiDbm = net.rssiDbm,
                wifiStandard = net.standard.label,
                security = net.security,
                timestampMs = now
            )
        }
        dao.insertWifiObservations(entities)
    }

    suspend fun recordBluetoothSnapshot(sessionId: Long, devices: List<BluetoothDeviceInfo>) {
        if (devices.isEmpty()) return
        val now = System.currentTimeMillis()
        val entities = devices.map { d ->
            BluetoothObservationEntity(
                sessionId = sessionId,
                address = d.address,
                isRandomizedAddress = d.isRandomizedAddress,
                name = d.name,
                manufacturer = d.manufacturer,
                category = d.category.name,
                technology = d.technology.label,
                rssiDbm = d.rssiDbm,
                txPowerDbm = d.txPowerDbm,
                bondStatus = d.bondStatus.name,
                serviceUuids = d.serviceUuids.joinToString(";"),
                timestampMs = now
            )
        }
        dao.insertBluetoothObservations(entities)
    }

    suspend fun getSessionAnalytics(session: MonitoringSessionEntity): SessionAnalytics {
        val wifiObs = dao.getWifiObservationsForSession(session.id)
        val btObs = dao.getBluetoothObservationsForSession(session.id)
        return computeAnalytics(session, wifiObs, btObs)
    }

    suspend fun saveBenchmark(entity: BenchmarkResultEntity): Long = dao.insertBenchmark(entity)

    suspend fun deleteBenchmark(id: Long) = dao.deleteBenchmark(id)

    suspend fun eraseAllLocalData() {
        dao.deleteAllSessions()
        dao.deleteAllBenchmarks()
    }

    companion object {
        fun computeAnalytics(
            session: MonitoringSessionEntity,
            wifiObs: List<WifiObservationEntity>,
            btObs: List<BluetoothObservationEntity>
        ): SessionAnalytics {
            var channelChanges = 0
            var widthChanges = 0
            val events = mutableListOf<RangeEvent>()

            val wifiSummaries = wifiObs.groupBy { it.bssid }.map { (bssid, list) ->
                val ordered = list.sortedBy { it.timestampMs }
                val channels = ordered.map { it.primaryChannel }.distinct()
                val widths = ordered.mapNotNull { it.channelWidthMhz }.distinct()
                if (channels.size > 1) channelChanges += (channels.size - 1)
                if (widths.size > 1) widthChanges += (widths.size - 1)

                val label = ordered.last().ssid.ifBlank { "<Oculta>" }
                events += RangeEvent(ordered.first().timestampMs, "Wi-Fi", bssid, label, enteredRange = true)
                val sessionEnd = session.endTimeMs ?: ordered.last().timestampMs
                if (sessionEnd - ordered.last().timestampMs > 90_000L) {
                    events += RangeEvent(ordered.last().timestampMs, "Wi-Fi", bssid, label, enteredRange = false)
                }

                WifiDeviceSessionSummary(
                    bssid = bssid,
                    ssid = ordered.last().ssid,
                    manufacturer = ordered.firstNotNullOfOrNull { it.manufacturer },
                    band = ordered.last().band,
                    sampleCount = ordered.size,
                    minRssi = ordered.minOf { it.rssiDbm },
                    maxRssi = ordered.maxOf { it.rssiDbm },
                    avgRssi = WifiChannelMath.roundOneDecimal(ordered.map { it.rssiDbm }.average()),
                    channelsObserved = channels,
                    widthsObserved = widths,
                    firstSeenMs = ordered.first().timestampMs,
                    lastSeenMs = ordered.last().timestampMs
                )
            }.sortedByDescending { it.maxRssi }

            val btSummaries = btObs.groupBy { it.address }.map { (addr, list) ->
                val ordered = list.sortedBy { it.timestampMs }
                val rssiValues = ordered.mapNotNull { it.rssiDbm }
                val label = ordered.firstNotNullOfOrNull { it.name } ?: ordered.last().category
                events += RangeEvent(ordered.first().timestampMs, "Bluetooth", addr, label, enteredRange = true)
                val sessionEnd = session.endTimeMs ?: ordered.last().timestampMs
                if (sessionEnd - ordered.last().timestampMs > 90_000L) {
                    events += RangeEvent(ordered.last().timestampMs, "Bluetooth", addr, label, enteredRange = false)
                }

                BluetoothDeviceSessionSummary(
                    address = addr,
                    isRandomized = ordered.any { it.isRandomizedAddress },
                    name = ordered.firstNotNullOfOrNull { it.name },
                    manufacturer = ordered.firstNotNullOfOrNull { it.manufacturer },
                    category = ordered.last().category,
                    technology = ordered.last().technology,
                    sampleCount = ordered.size,
                    minRssi = rssiValues.minOrNull(),
                    maxRssi = rssiValues.maxOrNull(),
                    avgRssi = if (rssiValues.isNotEmpty()) WifiChannelMath.roundOneDecimal(rssiValues.average()) else null,
                    firstSeenMs = ordered.first().timestampMs,
                    lastSeenMs = ordered.last().timestampMs
                )
            }.sortedByDescending { it.maxRssi ?: Int.MIN_VALUE }

            return SessionAnalytics(
                session = session,
                wifiSummaries = wifiSummaries,
                btSummaries = btSummaries,
                rangeEvents = events.sortedByDescending { it.timestampMs }.take(80),
                channelChangesCount = channelChanges,
                widthChangesCount = widthChanges
            )
        }
    }
}
