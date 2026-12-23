package com.example.data.repository

import com.example.data.db.BluetoothSnapshotEntity
import com.example.data.db.MonitoringSessionEntity
import com.example.data.db.SessionEventEntity
import com.example.data.db.WifiSnapshotEntity
import com.example.domain.engine.OuiDatabase
import com.example.domain.model.BluetoothAddressType
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Per-BSSID Wi-Fi access point summary for a monitoring session.
 */
data class WifiApSummary(
    val bssid: String,
    val ssid: String,
    val manufacturer: String?,
    val band: String,
    val sampleCount: Int,
    val minRssi: Int,
    val maxRssi: Int,
    val avgRssi: Int,
    val channelsObserved: Set<Int>,
    val widthsObserved: Set<Int>,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val isConnected: Boolean = false,
    val isRandomized: Boolean = false,
    val channel: Int? = channelsObserved.lastOrNull(),
    val widthMhz: Int? = widthsObserved.lastOrNull(),
    val security: String = "",
    val standard: String = "",
    val isDfs: Boolean = false,
    val frequencyMhz: Int? = null
) {
    val isRandomizedMac: Boolean get() = isRandomized
    val isHidden: Boolean get() = ssid.isBlank() || ssid == "<Hidden>"
    val primaryChannel: Int? get() = channel
    val channelWidthMhz: Int? get() = widthMhz
    val channelsSeen: Set<Int> get() = channelsObserved
    val widthsSeen: Set<Int> get() = widthsObserved
    val minRssiDbm: Int get() = minRssi
    val maxRssiDbm: Int get() = maxRssi
    val avgRssiDbm: Int get() = avgRssi
    val rssiSpread: Int get() = (maxRssi - minRssi).coerceAtLeast(0)
}

/**
 * Per-address Bluetooth device summary for a monitoring session.
 */
data class BtDeviceSummary(
    val address: String,
    val name: String?,
    val category: String,
    val manufacturer: String?,
    val technology: String,
    val sampleCount: Int,
    val minRssi: Int?,
    val maxRssi: Int?,
    val avgRssi: Int?,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val isRandomized: Boolean = false
) {
    val isRandomizedAddress: Boolean get() = isRandomized
    val addressType: String get() = if (isRandomized) "RANDOM" else "PUBLIC"
    val minRssiDbm: Int? get() = minRssi
    val maxRssiDbm: Int? get() = maxRssi
    val avgRssiDbm: Int? get() = avgRssi
}

/**
 * Device or AP range / presence transition event derived from session events.
 */
data class RangeEvent(
    val timestampMs: Long,
    val radioType: String,
    val label: String,
    val identifier: String,
    val enteredRange: Boolean,
    val type: String = radioType,
    val descriptionPt: String = label,
    val descriptionEn: String = label,
    val rssiDbm: Int? = null
) {
    val eventType: String get() = type
    val name: String get() = label
    val title: String get() = label
    val description: String get() = descriptionPt
    val details: String get() = descriptionPt
    val summary: String get() = descriptionPt
    val isEntry: Boolean get() = enteredRange
}

/**
 * Aggregated session analytics consumed by HistoryScreen and ReportExporter (CSV / JSON / PDF).
 */
data class SessionAnalytics(
    val session: MonitoringSessionEntity,
    val wifiSummaries: List<WifiApSummary> = emptyList(),
    val btSummaries: List<BtDeviceSummary> = emptyList(),
    val channelChangesCount: Int = 0,
    val widthChangesCount: Int = 0,
    val rangeEvents: List<RangeEvent> = emptyList(),
    val totalWifiSnapshots: Int = wifiSummaries.sumOf { it.sampleCount },
    val totalBtSnapshots: Int = btSummaries.sumOf { it.sampleCount },
    val totalEvents: Int = rangeEvents.size
) {
    val uniqueWifiCount: Int get() = wifiSummaries.size
    val uniqueBtCount: Int get() = btSummaries.size
    val channelChanges: Int get() = channelChangesCount
    val widthChanges: Int get() = widthChangesCount
    val enteredRangeCount: Int get() = rangeEvents.count { it.enteredRange }
    val leftRangeCount: Int get() = rangeEvents.count { !it.enteredRange }
    val totalSamples: Int get() = totalWifiSnapshots + totalBtSnapshots

    companion object {
        /**
         * Calculates session analytics from MonitoringSessionEntity, WifiSnapshotEntity,
         * BluetoothSnapshotEntity, and SessionEventEntity records.
         */
        fun calculate(
            session: MonitoringSessionEntity,
            wifiSnapshots: List<WifiSnapshotEntity>,
            btSnapshots: List<BluetoothSnapshotEntity>,
            events: List<SessionEventEntity>
        ): SessionAnalytics {
            // 1. Group Wi-Fi snapshots by BSSID
            val wifiSummaries = wifiSnapshots
                .groupBy { it.bssid }
                .map { (bssid, list) ->
                    val ordered = list.sortedBy { it.timestampMs }
                    val rssis = ordered.map { it.rssiDbm }
                    val channels = ordered.mapNotNull { it.primaryChannel }.toSortedSet()
                    val widths = ordered.mapNotNull { it.channelWidthMhz }.toSortedSet()
                    val resolvedSsid = ordered.lastOrNull { it.ssid.isNotBlank() }?.ssid ?: "<Hidden>"
                    val resolvedBand = ordered.lastOrNull { it.band.isNotBlank() }?.band ?: "Unknown"
                    val resolvedRandomized = ordered.any { it.isRandomized } ||
                        OuiDatabase.isLocallyAdministeredMac(bssid)
                    val resolvedMfr = ordered.lastOrNull { !it.manufacturer.isNullOrBlank() }?.manufacturer
                        ?: if (!resolvedRandomized) OuiDatabase.lookupWifiManufacturer(bssid) else null
                    WifiApSummary(
                        bssid = bssid,
                        ssid = resolvedSsid,
                        manufacturer = resolvedMfr,
                        band = resolvedBand,
                        sampleCount = ordered.size,
                        minRssi = rssis.minOrNull() ?: -100,
                        maxRssi = rssis.maxOrNull() ?: -100,
                        avgRssi = rssis.average().roundToInt(),
                        channelsObserved = channels,
                        widthsObserved = widths,
                        firstSeenMs = ordered.first().timestampMs,
                        lastSeenMs = ordered.last().timestampMs,
                        isConnected = ordered.any { it.isConnected },
                        isRandomized = resolvedRandomized,
                        channel = ordered.lastOrNull { it.primaryChannel != null }?.primaryChannel,
                        widthMhz = ordered.lastOrNull { it.channelWidthMhz != null }?.channelWidthMhz,
                        security = ordered.lastOrNull { !it.security.isNullOrBlank() }?.security.orEmpty(),
                        standard = ordered.lastOrNull { !it.standard.isNullOrBlank() }?.standard.orEmpty(),
                        isDfs = ordered.any { it.isDfs },
                        frequencyMhz = ordered.lastOrNull { it.frequencyMhz != null }?.frequencyMhz
                    )
                }
                .sortedWith(
                    compareByDescending<WifiApSummary> { it.isConnected }
                        .thenByDescending { it.avgRssi }
                )

            // 2. Count channel and width changes over time (prioritizing connected AP timeline)
            var channelChanges = 0
            var widthChanges = 0
            val connectedTimeline = wifiSnapshots.filter { it.isConnected }.sortedBy { it.timestampMs }
            if (connectedTimeline.size >= 2) {
                for (i in 1 until connectedTimeline.size) {
                    val prev = connectedTimeline[i - 1]
                    val curr = connectedTimeline[i]
                    if (prev.primaryChannel != null && curr.primaryChannel != null &&
                        prev.primaryChannel != curr.primaryChannel
                    ) {
                        channelChanges++
                    }
                    if (prev.channelWidthMhz != null && curr.channelWidthMhz != null &&
                        prev.channelWidthMhz != curr.channelWidthMhz
                    ) {
                        widthChanges++
                    }
                }
            } else {
                wifiSnapshots.groupBy { it.bssid }.values.forEach { apList ->
                    val ordered = apList.sortedBy { it.timestampMs }
                    for (i in 1 until ordered.size) {
                        val prev = ordered[i - 1]
                        val curr = ordered[i]
                        if (prev.primaryChannel != null && curr.primaryChannel != null &&
                            prev.primaryChannel != curr.primaryChannel
                        ) {
                            channelChanges++
                        }
                        if (prev.channelWidthMhz != null && curr.channelWidthMhz != null &&
                            prev.channelWidthMhz != curr.channelWidthMhz
                        ) {
                            widthChanges++
                        }
                    }
                }
            }

            // 3. Group Bluetooth snapshots by address
            val btSummaries = btSnapshots
                .groupBy { it.address }
                .map { (address, list) ->
                    val ordered = list.sortedBy { it.timestampMs }
                    val rssis = ordered.mapNotNull { it.rssiDbm }
                    val resolvedTech = ordered.lastOrNull { it.technology.isNotBlank() }?.technology ?: "UNKNOWN"
                    val isBle = resolvedTech.contains("BLE", ignoreCase = true) ||
                        resolvedTech.equals("LE", ignoreCase = true) ||
                        resolvedTech.contains("LOW_ENERGY", ignoreCase = true) ||
                        resolvedTech.contains("DUAL", ignoreCase = true)
                    val computedRandomized = OuiDatabase.isLocallyAdministeredMac(address) ||
                        (isBle && OuiDatabase.classifyBluetoothAddress(address, isBle = true) != BluetoothAddressType.PUBLIC)
                    val resolvedRandomized = ordered.any { it.isRandomized } || computedRandomized
                    val resolvedMfr = ordered.lastOrNull { !it.manufacturer.isNullOrBlank() }?.manufacturer
                        ?: if (!resolvedRandomized) OuiDatabase.lookupBluetoothManufacturer(address, isBle = isBle) else null
                    BtDeviceSummary(
                        address = address,
                        name = ordered.lastOrNull { !it.name.isNullOrBlank() }?.name,
                        category = ordered.lastOrNull { it.category.isNotBlank() }?.category ?: "UNKNOWN",
                        manufacturer = resolvedMfr,
                        technology = resolvedTech,
                        sampleCount = ordered.size,
                        minRssi = rssis.minOrNull(),
                        maxRssi = rssis.maxOrNull(),
                        avgRssi = if (rssis.isNotEmpty()) rssis.average().roundToInt() else null,
                        firstSeenMs = ordered.first().timestampMs,
                        lastSeenMs = ordered.last().timestampMs,
                        isRandomized = resolvedRandomized
                    )
                }
                .sortedByDescending { it.avgRssi ?: Int.MIN_VALUE }

            // 4. Derive range events from SessionEventEntity list
            val rangeEvents = events
                .filter { ev ->
                    val u = ev.type.uppercase(Locale.ROOT)
                    !u.contains("CHANNEL") && !u.contains("WIDTH")
                }
                .sortedBy { it.timestampMs }
                .map { ev ->
                    val label = ev.titlePt.takeIf { it.isNotBlank() }
                        ?: ev.descriptionPt.takeIf { it.isNotBlank() }
                        ?: ev.identifier.ifBlank { ev.type }
                    RangeEvent(
                        timestampMs = ev.timestampMs,
                        radioType = inferRadioType(ev.type),
                        label = label,
                        identifier = ev.identifier,
                        enteredRange = inferEnteredRange(ev.type),
                        type = ev.type,
                        descriptionPt = ev.descriptionPt.ifBlank { label },
                        descriptionEn = ev.descriptionEn.ifBlank { ev.titleEn.ifBlank { label } }
                    )
                }

            val eventChannelChanges = events.count {
                it.type.uppercase(Locale.ROOT).contains("CHANNEL")
            }
            val eventWidthChanges = events.count {
                it.type.uppercase(Locale.ROOT).contains("WIDTH")
            }

            return SessionAnalytics(
                session = session,
                wifiSummaries = wifiSummaries,
                btSummaries = btSummaries,
                channelChangesCount = maxOf(channelChanges, eventChannelChanges),
                widthChangesCount = maxOf(widthChanges, eventWidthChanges),
                rangeEvents = rangeEvents,
                totalWifiSnapshots = wifiSnapshots.size,
                totalBtSnapshots = btSnapshots.size,
                totalEvents = events.size
            )
        }

        private fun inferEnteredRange(type: String): Boolean {
            val u = type.uppercase(Locale.ROOT)
            if (u.contains("LOST") || u.contains("LEFT") || u.contains("LEAVE") ||
                u.contains("EXIT") || u.contains("OUT") || u.contains("DISCONNECT") ||
                u.contains("REMOVED") || u.contains("DISAPPEAR")
            ) {
                return false
            }
            return true
        }

        private fun inferRadioType(type: String): String {
            val u = type.uppercase(Locale.ROOT)
            return when {
                u.contains("BT") || u.contains("BLE") || u.contains("BLUETOOTH") -> "Bluetooth"
                u.contains("CELL") || u.contains("MOBILE") || u.contains("SIM") -> "Mobile"
                else -> "Wi-Fi"
            }
        }
    }
}
