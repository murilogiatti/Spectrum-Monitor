package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "benchmark_results")
data class BenchmarkResultEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val targetHost: String,
    val targetPort: Int,
    val protocol: String,
    val direction: String,
    val durationSec: Int,
    val ssid: String?,
    val band: String?,
    val primaryChannel: Int?,
    val channelWidthMhz: Int?,
    val phyRateMbps: Int?,
    val uploadMbps: Double?,
    val downloadMbps: Double?,
    val latencyMs: Double?,
    val jitterMs: Double?,
    val packetLossPercent: Double?
)

@Entity(tableName = "monitoring_sessions")
data class MonitoringSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val environmentTag: String = "",
    val startTimeMs: Long,
    val endTimeMs: Long? = null,
    val durationMs: Long = 0L,
    val wifiCount: Int = 0,
    val btCount: Int = 0,
    val eventCount: Int = 0,
    val configuredDurationMin: Int = 15,
    val backgroundMonitoring: Boolean = false,
    val anonymizeMacs: Boolean = false,
    val notes: String = ""
) {
    val isActive: Boolean get() = endTimeMs == null
}

@Entity(
    tableName = "wifi_snapshots",
    indices = [Index(value = ["sessionId"]), Index(value = ["timestampMs"])]
)
data class WifiSnapshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val timestampMs: Long,
    val ssid: String = "",
    val bssid: String,
    val band: String = "",
    val primaryChannel: Int? = null,
    val channelWidthMhz: Int? = null,
    val rssiDbm: Int,
    val isConnected: Boolean = false,
    val manufacturer: String? = null,
    val frequencyMhz: Int? = null,
    val security: String? = null,
    val standard: String? = null,
    val isDfs: Boolean = false,
    val isRandomized: Boolean = false
)

@Entity(
    tableName = "bluetooth_snapshots",
    indices = [Index(value = ["sessionId"]), Index(value = ["timestampMs"])]
)
data class BluetoothSnapshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val timestampMs: Long,
    val address: String,
    val name: String? = null,
    val category: String = "UNKNOWN",
    val manufacturer: String? = null,
    val technology: String = "UNKNOWN",
    val rssiDbm: Int? = null,
    val isRandomized: Boolean = false
)

@Entity(
    tableName = "session_events",
    indices = [Index(value = ["sessionId"]), Index(value = ["timestampMs"])]
)
data class SessionEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val timestampMs: Long,
    val type: String,
    val titlePt: String = "",
    val titleEn: String = "",
    val descriptionPt: String = "",
    val descriptionEn: String = "",
    val identifier: String = ""
)
