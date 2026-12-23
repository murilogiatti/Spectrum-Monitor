package com.example.data.repository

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
    val notes: String = ""
)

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
    val channel: Int? = channelsObserved.lastOrNull(),
    val widthMhz: Int? = widthsObserved.lastOrNull(),
    val isConnected: Boolean = false
)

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
    val lastSeenMs: Long
)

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
    val descriptionEn: String = label
)

/**
 * Aggregated session analytics consumed by HistoryScreen and ReportExporter (CSV / JSON / PDF).
 */
data class SessionAnalytics(
    val session: SessionInfo = SessionInfo(),
    val wifiSummaries: List<WifiApSummary> = emptyList(),
    val btSummaries: List<BtDeviceSummary> = emptyList(),
    val channelChangesCount: Int = 0,
    val widthChangesCount: Int = 0,
    val rangeEvents: List<RangeEvent> = emptyList()
) {
    private data class ParsedWifiSnapshot(
        val timestampMs: Long,
        val ssid: String,
        val bssid: String,
        val manufacturer: String?,
        val band: String,
        val channel: Int?,
        val widthMhz: Int?,
        val rssiDbm: Int,
        val isConnected: Boolean
    )

    private data class ParsedBtSnapshot(
        val timestampMs: Long,
        val address: String,
        val name: String?,
        val category: String,
        val manufacturer: String?,
        val technology: String,
        val rssiDbm: Int?
    )

    private data class ParsedEvent(
        val timestampMs: Long,
        val type: String,
        val radioType: String,
        val label: String,
        val identifier: String,
        val enteredRange: Boolean?,
        val descriptionPt: String,
        val descriptionEn: String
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
                    val resolvedMfr = ordered.lastOrNull { !it.manufacturer.isNullOrBlank() }?.manufacturer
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
                        channel = ordered.lastOrNull { it.channel != null }?.channel,
                        widthMhz = ordered.lastOrNull { it.widthMhz != null }?.widthMhz,
                        isConnected = ordered.any { it.isConnected }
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
                    BtDeviceSummary(
                        address = address,
                        name = ordered.lastOrNull { !it.name.isNullOrBlank() }?.name,
                        category = ordered.lastOrNull { it.category.isNotBlank() }?.category ?: "UNKNOWN",
                        manufacturer = ordered.lastOrNull { !it.manufacturer.isNullOrBlank() }?.manufacturer,
                        technology = ordered.lastOrNull { it.technology.isNotBlank() }?.technology ?: "UNKNOWN",
                        sampleCount = ordered.size,
                        minRssi = rssis.minOrNull(),
                        maxRssi = rssis.maxOrNull(),
                        avgRssi = if (rssis.isNotEmpty()) rssis.average().roundToInt() else null,
                        firstSeenMs = ordered.first().timestampMs,
                        lastSeenMs = ordered.last().timestampMs
                    )
                }
                .sortedByDescending { it.avgRssi ?: Int.MIN_VALUE }

            // 4. Derive range events from SessionEventEntity list
            val rangeEvents = parsedEvents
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
                        descriptionEn = ev.descriptionEn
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
                rangeEvents = rangeEvents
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
                wifiCount = readInt(obj, "wifiCount") ?: wifiSize,
                btCount = readInt(obj, "btCount", "bluetoothCount") ?: btSize,
                eventCount = readInt(obj, "eventCount") ?: eventSize,
                isActive = readBoolean(obj, "isActive", "active") ?: (end == null),
                isBackground = bg,
                backgroundEnabled = bg,
                notes = readString(obj, "notes", "note") ?: ""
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
                isConnected = readBoolean(obj, "isConnected", "connected") ?: false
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
                rssiDbm = readInt(obj, "rssiDbm", "rssi")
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
                enteredRange = readBoolean(obj, "enteredRange"),
                descriptionPt = descPt.ifBlank { label },
                descriptionEn = descEn.ifBlank { label }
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
                        return runCatching { m.invoke(obj) }.getOrNull()
                    }
                }
                val f = runCatching { clazz.getDeclaredField(name) }.getOrNull()
                if (f != null) {
                    return runCatching {
                        f.isAccessible = true
                        f.get(obj)
                    }.getOrNull()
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
