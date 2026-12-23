package com.example.data.repository

import com.example.domain.engine.OuiDatabase
import com.example.domain.model.BluetoothAddressType
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Session metadata mirror exposed via [SessionAnalytics.session].
 * Preserves all fields of MonitoringSessionEntity without duplicating the Room @Entity class.
 */
data class SessionInfo(
    val id: Long = 0L,
    val name: String = "",
    val environmentTag: String = "",
    val tag: String = environmentTag,
    val startTimeMs: Long = 0L,
    val endTimeMs: Long? = null,
    val durationMs: Long = 0L,
    val intervalSeconds: Int = 10,
    val sampleIntervalSec: Int = intervalSeconds,
    val wifiCount: Int = 0,
    val btCount: Int = 0,
    val eventCount: Int = 0,
    val isActive: Boolean = false,
    val isBackground: Boolean = false,
    val backgroundEnabled: Boolean = isBackground,
    val notes: String = "",
    val isAnonymized: Boolean = false
) {
    val wifiSnapshotCount: Int get() = wifiCount
    val btSnapshotCount: Int get() = btCount
    val bluetoothCount: Int get() = btCount
    val eventsCount: Int get() = eventCount
    val sampleCount: Int get() = wifiCount + btCount
    val anonymized: Boolean get() = isAnonymized
}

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
    val session: SessionInfo = SessionInfo(),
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

    private data class ParsedWifiSnapshot(
        val timestampMs: Long,
        val ssid: String,
        val bssid: String,
        val manufacturer: String?,
        val band: String,
        val channel: Int?,
        val widthMhz: Int?,
        val rssiDbm: Int,
        val isConnected: Boolean,
        val isRandomized: Boolean?,
        val security: String,
        val standard: String,
        val isDfs: Boolean,
        val frequencyMhz: Int?
    )

    private data class ParsedBtSnapshot(
        val timestampMs: Long,
        val address: String,
        val name: String?,
        val category: String,
        val manufacturer: String?,
        val technology: String,
        val rssiDbm: Int?,
        val isRandomized: Boolean?
    )

    private data class ParsedEvent(
        val timestampMs: Long,
        val type: String,
        val radioType: String,
        val label: String,
        val identifier: String,
        val enteredRange: Boolean?,
        val descriptionPt: String,
        val descriptionEn: String,
        val rssiDbm: Int?
    )

    companion object {
        /**
         * Calculates session analytics from MonitoringSessionEntity, WifiSnapshotEntity,
         * BluetoothSnapshotEntity, and SessionEventEntity records.
         */
        fun calculate(
            session: Any,
            wifiSnapshots: List<Any>,
            btSnapshots: List<Any>,
            events: List<Any>
        ): SessionAnalytics {
            val sessionInfo = parseSession(session, wifiSnapshots.size, btSnapshots.size, events.size)
            val parsedWifi = wifiSnapshots.mapNotNull(::parseWifiSnapshot)
            val parsedBt = btSnapshots.mapNotNull(::parseBtSnapshot)
            val parsedEvents = events.mapNotNull(::parseEvent)

            // 1. Group Wi-Fi snapshots by BSSID
            val wifiSummaries = parsedWifi
                .groupBy { it.bssid }
                .map { (bssid, list) ->
                    val ordered = list.sortedBy { it.timestampMs }
                    val rssis = ordered.map { it.rssiDbm }
                    val channels = ordered.mapNotNull { it.channel }.toSortedSet()
                    val widths = ordered.mapNotNull { it.widthMhz }.toSortedSet()
                    val resolvedSsid = ordered.lastOrNull { it.ssid.isNotBlank() }?.ssid ?: "<Hidden>"
                    val resolvedBand = ordered.lastOrNull { it.band.isNotBlank() }?.band ?: "Unknown"
                    val resolvedRandomized = ordered.lastOrNull { it.isRandomized != null }?.isRandomized
                        ?: OuiDatabase.isLocallyAdministeredMac(bssid)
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
                        channel = ordered.lastOrNull { it.channel != null }?.channel,
                        widthMhz = ordered.lastOrNull { it.widthMhz != null }?.widthMhz,
                        security = ordered.lastOrNull { it.security.isNotBlank() }?.security ?: "",
                        standard = ordered.lastOrNull { it.standard.isNotBlank() }?.standard ?: "",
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
            val connectedTimeline = parsedWifi.filter { it.isConnected }.sortedBy { it.timestampMs }
            if (connectedTimeline.size >= 2) {
                for (i in 1 until connectedTimeline.size) {
                    val prev = connectedTimeline[i - 1]
                    val curr = connectedTimeline[i]
                    if (prev.channel != null && curr.channel != null && prev.channel != curr.channel) {
                        channelChanges++
                    }
                    if (prev.widthMhz != null && curr.widthMhz != null && prev.widthMhz != curr.widthMhz) {
                        widthChanges++
                    }
                }
            } else {
                parsedWifi.groupBy { it.bssid }.values.forEach { apList ->
                    val ordered = apList.sortedBy { it.timestampMs }
                    for (i in 1 until ordered.size) {
                        val prev = ordered[i - 1]
                        val curr = ordered[i]
                        if (prev.channel != null && curr.channel != null && prev.channel != curr.channel) {
                            channelChanges++
                        }
                        if (prev.widthMhz != null && curr.widthMhz != null && prev.widthMhz != curr.widthMhz) {
                            widthChanges++
                        }
                    }
                }
            }

            // 3. Group Bluetooth snapshots by address
            val btSummaries = parsedBt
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
                    val resolvedRandomized = ordered.lastOrNull { it.isRandomized != null }?.isRandomized
                        ?: computedRandomized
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
            val rangeEvents = parsedEvents
                .filter { ev ->
                    if (ev.enteredRange != null) {
                        true
                    } else {
                        val u = ev.type.uppercase(Locale.ROOT)
                        !u.contains("CHANNEL") && !u.contains("WIDTH")
                    }
                }
                .sortedBy { it.timestampMs }
                .map { ev ->
                    val entered = ev.enteredRange ?: inferEnteredRange(ev.type)
                    RangeEvent(
                        timestampMs = ev.timestampMs,
                        radioType = ev.radioType,
                        label = ev.label,
                        identifier = ev.identifier,
                        enteredRange = entered,
                        type = ev.type,
                        descriptionPt = ev.descriptionPt,
                        descriptionEn = ev.descriptionEn,
                        rssiDbm = ev.rssiDbm
                    )
                }

            val eventChannelChanges = parsedEvents.count {
                it.type.uppercase(Locale.ROOT).contains("CHANNEL")
            }
            val eventWidthChanges = parsedEvents.count {
                it.type.uppercase(Locale.ROOT).contains("WIDTH")
            }

            return SessionAnalytics(
                session = sessionInfo,
                wifiSummaries = wifiSummaries,
                btSummaries = btSummaries,
                channelChangesCount = maxOf(channelChanges, eventChannelChanges),
                widthChangesCount = maxOf(widthChanges, eventWidthChanges),
                rangeEvents = rangeEvents,
                totalWifiSnapshots = parsedWifi.size,
                totalBtSnapshots = parsedBt.size,
                totalEvents = parsedEvents.size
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

        private fun parseSession(obj: Any, wifiSize: Int, btSize: Int, eventSize: Int): SessionInfo {
            if (obj is SessionInfo) return obj
            val start = readLong(obj, "startTimeMs", "startedAtMs", "startMs") ?: 0L
            val end = readLong(obj, "endTimeMs", "endedAtMs", "endMs")
            val rawDuration = readLong(obj, "durationMs")
            val duration = rawDuration ?: if (end != null) (end - start).coerceAtLeast(0L) else 0L
            val envTag = readString(obj, "environmentTag", "tag", "locationTag") ?: ""
            val interval = readInt(obj, "intervalSeconds", "sampleIntervalSec", "intervalSec") ?: 10
            val bg = readBoolean(obj, "isBackground", "backgroundEnabled", "background") ?: false
            return SessionInfo(
                id = readLong(obj, "id", "sessionId") ?: 0L,
                name = readString(obj, "name", "title") ?: "",
                environmentTag = envTag,
                tag = envTag,
                startTimeMs = start,
                endTimeMs = end,
                durationMs = duration,
                intervalSeconds = interval,
                sampleIntervalSec = interval,
                wifiCount = readInt(obj, "wifiCount", "wifiSnapshotCount") ?: wifiSize,
                btCount = readInt(obj, "btCount", "bluetoothCount", "btSnapshotCount") ?: btSize,
                eventCount = readInt(obj, "eventCount", "eventsCount") ?: eventSize,
                isActive = readBoolean(obj, "isActive", "active") ?: (end == null),
                isBackground = bg,
                backgroundEnabled = bg,
                notes = readString(obj, "notes", "note") ?: "",
                isAnonymized = readBoolean(obj, "isAnonymized", "anonymized") ?: false
            )
        }

        private fun parseWifiSnapshot(obj: Any): ParsedWifiSnapshot? {
            val bssid = readString(obj, "bssid", "macAddress", "address") ?: return null
            val rssi = readInt(obj, "rssiDbm", "rssi", "level") ?: return null
            return ParsedWifiSnapshot(
                timestampMs = readLong(obj, "timestampMs", "timestamp") ?: 0L,
                ssid = readString(obj, "ssid")?.ifBlank { "<Hidden>" } ?: "<Hidden>",
                bssid = bssid,
                manufacturer = readString(obj, "manufacturer", "vendor"),
                band = readString(obj, "band") ?: "Unknown",
                channel = readInt(obj, "primaryChannel", "channel"),
                widthMhz = readInt(obj, "channelWidthMhz", "widthMhz"),
                rssiDbm = rssi,
                isConnected = readBoolean(obj, "isConnected", "connected") ?: false,
                isRandomized = readBoolean(obj, "isRandomized", "isRandomizedMac", "randomized"),
                security = readString(obj, "security") ?: "",
                standard = readString(obj, "standard", "wifiStandard") ?: "",
                isDfs = readBoolean(obj, "isDfs", "dfs") ?: false,
                frequencyMhz = readInt(obj, "frequencyMhz", "freqMhz", "frequency")
            )
        }

        private fun parseBtSnapshot(obj: Any): ParsedBtSnapshot? {
            val address = readString(obj, "address", "macAddress") ?: return null
            return ParsedBtSnapshot(
                timestampMs = readLong(obj, "timestampMs", "timestamp") ?: 0L,
                address = address,
                name = readString(obj, "name", "deviceName"),
                category = readString(obj, "category") ?: "UNKNOWN",
                manufacturer = readString(obj, "manufacturer", "vendor"),
                technology = readString(obj, "technology", "tech") ?: "UNKNOWN",
                rssiDbm = readInt(obj, "rssiDbm", "rssi"),
                isRandomized = readBoolean(obj, "isRandomized", "isRandomizedAddress", "randomized", "isRandomizedMac")
            )
        }

        private fun parseEvent(obj: Any): ParsedEvent? {
            val type = readString(obj, "type", "eventType") ?: return null
            val radioType = readString(obj, "radioType") ?: inferRadioType(type)
            val identifier = readString(obj, "identifier", "bssid", "address", "target") ?: ""
            val titlePt = readString(obj, "titlePt", "title") ?: ""
            val titleEn = readString(obj, "titleEn", "title") ?: titlePt
            val descPt = readString(obj, "descriptionPt", "description", "messagePt", "message") ?: titlePt
            val descEn = readString(obj, "descriptionEn", "description", "messageEn", "message") ?: titleEn
            val label = readString(obj, "label", "name", "ssid", "deviceName")
                ?.takeIf { it.isNotBlank() }
                ?: titlePt.takeIf { it.isNotBlank() }
                ?: descPt.takeIf { it.isNotBlank() }
                ?: identifier.ifBlank { type }
            return ParsedEvent(
                timestampMs = readLong(obj, "timestampMs", "timestamp") ?: 0L,
                type = type,
                radioType = radioType,
                label = label,
                identifier = identifier,
                enteredRange = readBoolean(obj, "enteredRange", "isEntry"),
                descriptionPt = descPt.ifBlank { label },
                descriptionEn = descEn.ifBlank { label },
                rssiDbm = readInt(obj, "rssiDbm", "rssi")
            )
        }

        private fun readProp(obj: Any, vararg names: String): Any? {
            val clazz = obj.javaClass
            for (name in names) {
                val cap = name.replaceFirstChar { it.uppercaseChar() }
                val candidates = listOf("get$cap", name, "is$cap")
                for (methodName in candidates) {
                    val m = runCatching { clazz.getMethod(methodName) }.getOrNull()
                    if (m != null && m.parameterCount == 0) {
                        val value = runCatching { m.invoke(obj) }.getOrNull()
                        if (value != null) return value
                    }
                }
                val f = runCatching { clazz.getDeclaredField(name) }.getOrNull()
                if (f != null) {
                    val value = runCatching {
                        f.isAccessible = true
                        f.get(obj)
                    }.getOrNull()
                    if (value != null) return value
                }
            }
            return null
        }

        private fun readString(obj: Any, vararg names: String): String? {
            return when (val v = readProp(obj, *names)) {
                is String -> v
                is Enum<*> -> v.name
                else -> v?.toString()
            }
        }

        private fun readInt(obj: Any, vararg names: String): Int? {
            return when (val v = readProp(obj, *names)) {
                is Int -> v
                is Number -> v.toInt()
                else -> null
            }
        }

        private fun readLong(obj: Any, vararg names: String): Long? {
            return when (val v = readProp(obj, *names)) {
                is Long -> v
                is Number -> v.toLong()
                else -> null
            }
        }

        private fun readBoolean(obj: Any, vararg names: String): Boolean? {
            return readProp(obj, *names) as? Boolean
        }
    }
}
