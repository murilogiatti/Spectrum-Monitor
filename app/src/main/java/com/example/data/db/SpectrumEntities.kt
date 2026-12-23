package com.example.data.db

import androidx.room.Entity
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
