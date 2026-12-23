package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "monitoring_sessions")
data class MonitoringSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val environmentTag: String,
    val startTimeMs: Long,
    val endTimeMs: Long? = null,
    val configuredDurationMin: Int,
    val isActive: Boolean = true,
    val backgroundEnabled: Boolean = false
)

@Entity(
    tableName = "wifi_observations",
    foreignKeys = [
        ForeignKey(
            entity = MonitoringSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId"), Index("bssid")]
)
data class WifiObservationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val bssid: String,
    val ssid: String,
    val manufacturer: String?,
    val band: String,
    val frequencyMhz: Int,
    val primaryChannel: Int,
    val centerChannel: Int?,
    val channelWidthMhz: Int?,
    val rssiDbm: Int,
    val wifiStandard: String,
    val security: String,
    val timestampMs: Long
)

@Entity(
    tableName = "bluetooth_observations",
    foreignKeys = [
        ForeignKey(
            entity = MonitoringSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId"), Index("address")]
)
data class BluetoothObservationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val address: String,
    val isRandomizedAddress: Boolean,
    val name: String?,
    val manufacturer: String?,
    val category: String,
    val technology: String,
    val rssiDbm: Int?,
    val txPowerDbm: Int?,
    val bondStatus: String,
    val serviceUuids: String,
    val timestampMs: Long
)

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
