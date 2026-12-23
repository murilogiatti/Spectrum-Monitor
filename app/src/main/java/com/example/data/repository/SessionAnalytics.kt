package com.example.data.repository

import java.util.Locale
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Summary of a monitoring session exposed via [SessionAnalytics.session].
 */
data class SessionInfo(
    val id: Long = 0L,
    val name: String = "",
    val tag: String = "",
    val startTimeMs: Long = 0L,
    val endTimeMs: Long = 0L,
    val durationMs: Long = 0L,
    val wifiCount: Int = 0,
    val btCount: Int = 0,
    val eventCount: Int = 0,
    val isActive: Boolean = false,
    val isBackground: Boolean = false
)

/**
 * Per-BSSID Wi-Fi access point summary for a monitoring session.
 */
data class WifiApSummary(
    val bssid: String,
    val ssid: String?,
    val band: String?,
    val channel: Int?,
    val widthMhz: Int?,
    val minRssi: Int,
    val avgRssi: Double,
    val maxRssi: Int,
    val sampleCount: Int,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val channelsSeen: Set<Int>,
    val widthsSeen: Set<Int>,
    val isConnected: Boolean
)

/**
 * Per-address Bluetooth device summary for a monitoring session.
 */
data class BtDeviceSummary(
    val address: String,
    val name: String?,
    val category: String?,
    val technology: String?,
    val minRssi: Int,
    val avgRssi: Double,
    val maxRssi: Int,
    val sampleCount: Int,
    val firstSeenMs: Long,
    val lastSeenMs: Long
)

/**
 * Device or AP range / presence transition event derived from session events.
 */
data class RangeEvent(
    val timestampMs: Long,
    val identifier: String,
    val type: String,
    val enteredRange: Boolean,
    val descriptionPt: String,
    val descriptionEn: String
)

/**
 * Aggregated session analytics used by HistoryScreen and ReportExporter (CSV / JSON / PDF).
 */
data class SessionAnalytics(
    val session: SessionInfo = SessionInfo(),
    val wifiSummaries: List<WifiApSummary> = emptyList(),
    val btSummaries: List<BtDeviceSummary> = emptyList(),
    val channelChangesCount: Int = 0,
    val widthChangesCount: Int = 0,
    val rangeEvents: List<RangeEvent> = emptyList(),
    val wifi: WifiAnalytics = WifiAnalytics(),
    val bluetooth: BluetoothAnalytics = BluetoothAnalytics(),
    val events: EventAnalytics = EventAnalytics()
) {
    data class WifiNetworkHighlight(
        val ssid: String,
        val bssid: String = "",
        val rssiDbm: Int
    )

    data class WifiTopNetwork(
        val ssid: String,
        val bssid: String,
        val samples: Int,
        val avgRssiDbm: Double
    )

    data class WifiAnalytics(
        val totalSnapshots: Int = 0,
        val uniqueBssids: Int = 0,
        val uniqueSsids: Int = 0,
        val avgRssiDbm: Double? = null,
        val minRssiDbm: Int? = null,
        val maxRssiDbm: Int? = null,
        val strongestNetwork: WifiNetworkHighlight? = null,
        val weakestNetwork: WifiNetworkHighlight? = null,
        val dominantBand: String? = null,
        val dominantChannel: Int? = null,
        val channelDistribution: Map<Int, Int> = emptyMap(),
        val mostCongestedChannel: Int? = null,
        val mostCongestedChannelCount: Int = 0,
        val roamingCount: Int = 0,
        val disconnectCount: Int = 0,
        val rssiStdDev: Double = 0.0,
        val stabilityScore: Int = 100,
        val topNetworks: List<WifiTopNetwork> = emptyList()
    )

    data class BluetoothDeviceHighlight(
        val name: String?,
        val address: String,
        val rssiDbm: Int
    )

    data class BluetoothTopDevice(
        val name: String?,
        val address: String,
        val samples: Int,
        val avgRssiDbm: Double
    )

    data class BluetoothAnalytics(
        val totalSnapshots: Int = 0,
        val uniqueDevices: Int = 0,
        val classicCount: Int = 0,
        val bleCount: Int = 0,
        val avgRssiDbm: Double? = null,
        val strongestDevice: BluetoothDeviceHighlight? = null,
        val topDevices: List<BluetoothTopDevice> = emptyList(),
        val newDeviceEvents: Int = 0,
        val lostDeviceEvents: Int = 0
    )

    data class SessionEventHighlight(
        val timestampMs: Long,
        val titlePt: String,
        val titleEn: String
    )

    data class EventAnalytics(
        val totalEvents: Int = 0,
        val wifiConnectedCount: Int = 0,
        val wifiDisconnectedCount: Int = 0,
        val btNewDeviceCount: Int = 0,
        val btLostDeviceCount: Int = 0,
        val channelChangeCount: Int = 0,
        val latestEvent: SessionEventHighlight? = null
    )

    private data class ParsedWifiSnapshot(
        val timestampMs: Long,
        val ssid: String?,
        val bssid: String,
        val band: String?,
        val channel: Int?,
        val widthMhz: Int?,
        val rssiDbm: Int,
        val isConnected: Boolean
    )

    private data class ParsedBtSnapshot(
        val timestampMs: Long,
        val address: String,
        val name: String?,
        val category: String?,
        val technology: String?,
        val rssiDbm: Int?
    )

    private data class ParsedEvent(
        val timestampMs: Long,
        val type: String,
        val identifier: String,
        val enteredRange: Boolean?,
        val titlePt: String,
        val titleEn: String,
        val descriptionPt: String,
        val descriptionEn: String
    )

    companion object {
        /**
         * Calculates session analytics from Room entities (MonitoringSessionEntity,
         * WifiSnapshotEntity, BluetoothSnapshotEntity, SessionEventEntity).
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
                    val latest = ordered.last()
                    val resolvedSsid = ordered.lastOrNull { !it.ssid.isNullOrBlank() }?.ssid ?: latest.ssid
                    WifiApSummary(
                        bssid = bssid,
                        ssid = resolvedSsid,
                        band = ordered.lastOrNull { !it.band.isNullOrBlank() }?.band,
                        channel = ordered.lastOrNull { it.channel != null }?.channel,
                        widthMhz = ordered.lastOrNull { it.widthMhz != null }?.widthMhz,
                        minRssi = rssis.minOrNull() ?: -100,
                        avgRssi = roundOneDecimal(rssis.average()),
                        maxRssi = rssis.maxOrNull() ?: -100,
                        sampleCount = ordered.size,
                        firstSeenMs = ordered.first().timestampMs,
                        lastSeenMs = ordered.last().timestampMs,
                        channelsSeen = channels,
                        widthsSeen = widths,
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
                // Fallback: count channel/width transitions observed per BSSID across the session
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
                    val minR = rssis.minOrNull() ?: -100
                    val maxR = rssis.maxOrNull() ?: -100
                    val avgR = if (rssis.isNotEmpty()) roundOneDecimal(rssis.average()) else -100.0
                    BtDeviceSummary(
                        address = address,
                        name = ordered.lastOrNull { !it.name.isNullOrBlank() }?.name,
                        category = ordered.lastOrNull { !it.category.isNullOrBlank() }?.category,
                        technology = ordered.lastOrNull { !it.technology.isNullOrBlank() }?.technology,
                        minRssi = minR,
                        avgRssi = avgR,
                        maxRssi = maxR,
                        sampleCount = ordered.size,
                        firstSeenMs = ordered.first().timestampMs,
                        lastSeenMs = ordered.last().timestampMs
                    )
                }
                .sortedByDescending { it.avgRssi }

            // 4. Derive range events from SessionEventEntity list
            val rangeEvents = parsedEvents
                .sortedBy { it.timestampMs }
                .map { ev ->
                    val entered = ev.enteredRange ?: inferEnteredRange(ev.type)
                    val descPt = ev.descriptionPt.ifBlank { ev.titlePt.ifBlank { ev.type } }
                    val descEn = ev.descriptionEn.ifBlank { ev.titleEn.ifBlank { ev.type } }
                    RangeEvent(
                        timestampMs = ev.timestampMs,
                        identifier = ev.identifier,
                        type = ev.type,
                        enteredRange = entered,
                        descriptionPt = descPt,
                        descriptionEn = descEn
                    )
                }

            val eventChannelChanges = parsedEvents.count {
                val t = it.type.uppercase(Locale.ROOT)
                t.contains("CHANNEL")
            }
            val eventWidthChanges = parsedEvents.count {
                val t = it.type.uppercase(Locale.ROOT)
                t.contains("WIDTH")
            }
            val finalChannelChanges = maxOf(channelChanges, eventChannelChanges)
            val finalWidthChanges = maxOf(widthChanges, eventWidthChanges)

            // 5. Populate supplementary nested analytics summaries
            val eventAnalytics = buildEventAnalytics(parsedEvents, finalChannelChanges)
            val wifiAnalytics = buildWifiAnalytics(parsedWifi, parsedEvents, eventAnalytics, finalChannelChanges)
            val btAnalytics = buildBtAnalytics(parsedBt, btSummaries, eventAnalytics)

            return SessionAnalytics(
                session = sessionInfo,
                wifiSummaries = wifiSummaries,
                btSummaries = btSummaries,
                channelChangesCount = finalChannelChanges,
                widthChangesCount = finalWidthChanges,
                rangeEvents = rangeEvents,
                wifi = wifiAnalytics,
                bluetooth = btAnalytics,
                events = eventAnalytics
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

        private fun buildEventAnalytics(
            events: List<ParsedEvent>,
            channelChanges: Int
        ): EventAnalytics {
            if (events.isEmpty()) return EventAnalytics(channelChangeCount = channelChanges)
            var wifiConn = 0
            var wifiDisc = 0
            var btNew = 0
            var btLost = 0
            events.forEach { ev ->
                val u = ev.type.uppercase(Locale.ROOT)
                when {
                    u.contains("WIFI") && u.contains("DISCONNECT") -> wifiDisc++
                    u.contains("WIFI") && u.contains("CONNECT") -> wifiConn++
                    (u.contains("BT") || u.contains("BLUETOOTH")) && !inferEnteredRange(u) -> btLost++
                    u.contains("BT") || u.contains("BLUETOOTH") -> btNew++
                }
            }
            val latest = events.maxByOrNull { it.timestampMs }?.let {
                SessionEventHighlight(
                    timestampMs = it.timestampMs,
                    titlePt = it.titlePt.ifBlank { it.descriptionPt },
                    titleEn = it.titleEn.ifBlank { it.descriptionEn }
                )
            }
            return EventAnalytics(
                totalEvents = events.size,
                wifiConnectedCount = wifiConn,
                wifiDisconnectedCount = wifiDisc,
                btNewDeviceCount = btNew,
                btLostDeviceCount = btLost,
                channelChangeCount = channelChanges,
                latestEvent = latest
            )
        }

        private fun buildWifiAnalytics(
            snapshots: List<ParsedWifiSnapshot>,
            events: List<ParsedEvent>,
            eventAnalytics: EventAnalytics,
            channelChanges: Int
        ): WifiAnalytics {
            if (snapshots.isEmpty()) {
                return WifiAnalytics(
                    roamingCount = events.count { it.type.uppercase(Locale.ROOT).contains("ROAM") },
                    disconnectCount = eventAnalytics.wifiDisconnectedCount
                )
            }
            val rssis = snapshots.map { it.rssiDbm }
            val mean = rssis.average()
            val stdDev = roundOneDecimal(sqrt(rssis.map { (it - mean).pow(2) }.average()))

            val strongest = snapshots.maxByOrNull { it.rssiDbm }?.let {
                WifiNetworkHighlight(it.ssid?.ifBlank { "<Hidden>" } ?: "<Hidden>", it.bssid, it.rssiDbm)
            }
            val weakest = snapshots.minByOrNull { it.rssiDbm }?.let {
                WifiNetworkHighlight(it.ssid?.ifBlank { "<Hidden>" } ?: "<Hidden>", it.bssid, it.rssiDbm)
            }
            val dominantBand = snapshots.mapNotNull { it.band }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
            val channelDist = snapshots.mapNotNull { it.channel }.groupingBy { it }.eachCount().toSortedMap()
            val dominantChannel = channelDist.maxByOrNull { it.value }?.key
            val congestedEntry = snapshots.filter { it.channel != null }
                .groupBy { it.channel!! }
                .mapValues { (_, list) -> list.map { it.bssid }.distinct().size }
                .maxByOrNull { it.value }

            val connectedOrdered = snapshots.filter { it.isConnected }.sortedBy { it.timestampMs }
            var inferredRoams = 0
            for (i in 1 until connectedOrdered.size) {
                if (connectedOrdered[i].bssid != connectedOrdered[i - 1].bssid) inferredRoams++
            }
            val roamingCount = maxOf(inferredRoams, events.count { it.type.uppercase(Locale.ROOT).contains("ROAM") })
            val stabilityPenalty = (stdDev * 4.0) + (eventAnalytics.wifiDisconnectedCount * 12.0) + (roamingCount * 6.0) + (channelChanges * 5.0)
            val stabilityScore = (100.0 - stabilityPenalty).roundToInt().coerceIn(0, 100)

            val topNetworks = snapshots.groupBy { it.bssid }
                .map { (bssid, list) ->
                    WifiTopNetwork(
                        ssid = list.lastOrNull { !it.ssid.isNullOrBlank() }?.ssid ?: "<Hidden>",
                        bssid = bssid,
                        samples = list.size,
                        avgRssiDbm = roundOneDecimal(list.map { it.rssiDbm }.average())
                    )
                }
                .sortedWith(compareByDescending<WifiTopNetwork> { it.samples }.thenByDescending { it.avgRssiDbm })
                .take(8)

            return WifiAnalytics(
                totalSnapshots = snapshots.size,
                uniqueBssids = snapshots.map { it.bssid }.distinct().size,
                uniqueSsids = snapshots.map { it.ssid?.ifBlank { "<Hidden>" } ?: "<Hidden>" }.distinct().size,
                avgRssiDbm = roundOneDecimal(mean),
                minRssiDbm = rssis.minOrNull(),
                maxRssiDbm = rssis.maxOrNull(),
                strongestNetwork = strongest,
                weakestNetwork = weakest,
                dominantBand = dominantBand,
                dominantChannel = dominantChannel,
                channelDistribution = channelDist,
                mostCongestedChannel = congestedEntry?.key,
                mostCongestedChannelCount = congestedEntry?.value ?: 0,
                roamingCount = roamingCount,
                disconnectCount = eventAnalytics.wifiDisconnectedCount,
                rssiStdDev = stdDev,
                stabilityScore = stabilityScore,
                topNetworks = topNetworks
            )
        }

        private fun buildBtAnalytics(
            snapshots: List<ParsedBtSnapshot>,
            summaries: List<BtDeviceSummary>,
            eventAnalytics: EventAnalytics
        ): BluetoothAnalytics {
            if (snapshots.isEmpty()) {
                return BluetoothAnalytics(
                    newDeviceEvents = eventAnalytics.btNewDeviceCount,
                    lostDeviceEvents = eventAnalytics.btLostDeviceCount
                )
            }
            val validRssis = snapshots.mapNotNull { it.rssiDbm }
            val classicCount = summaries.count { it.technology?.contains("CLASSIC", ignoreCase = true) == true }
            val bleCount = summaries.count {
                val t = it.technology.orEmpty()
                t.contains("BLE", ignoreCase = true) || t.contains("LE", ignoreCase = true)
            }
            val strongest = snapshots.filter { it.rssiDbm != null }
                .maxByOrNull { it.rssiDbm!! }
                ?.let { BluetoothDeviceHighlight(it.name, it.address, it.rssiDbm!!) }

            val topDevices = summaries
                .sortedWith(compareByDescending<BtDeviceSummary> { it.sampleCount }.thenByDescending { it.avgRssi })
                .take(8)
                .map { BluetoothTopDevice(it.name, it.address, it.sampleCount, it.avgRssi) }

            return BluetoothAnalytics(
                totalSnapshots = snapshots.size,
                uniqueDevices = summaries.size,
                classicCount = classicCount,
                bleCount = bleCount,
                avgRssiDbm = if (validRssis.isNotEmpty()) roundOneDecimal(validRssis.average()) else null,
                strongestDevice = strongest,
                topDevices = topDevices,
                newDeviceEvents = eventAnalytics.btNewDeviceCount,
                lostDeviceEvents = eventAnalytics.btLostDeviceCount
            )
        }

        private fun parseSession(obj: Any, wifiSize: Int, btSize: Int, eventSize: Int): SessionInfo {
            if (obj is SessionInfo) return obj
            val start = readLong(obj, "startTimeMs", "startedAtMs", "startMs") ?: 0L
            val rawEnd = readLong(obj, "endTimeMs", "endedAtMs", "endMs")
            val rawDuration = readLong(obj, "durationMs")
            val end = rawEnd ?: if (rawDuration != null && rawDuration > 0L) start + rawDuration else start
            val duration = rawDuration ?: (end - start).coerceAtLeast(0L)
            return SessionInfo(
                id = readLong(obj, "id", "sessionId") ?: 0L,
                name = readString(obj, "name", "title") ?: "",
                tag = readString(obj, "tag", "locationTag") ?: "",
                startTimeMs = start,
                endTimeMs = end,
                durationMs = duration,
                wifiCount = readInt(obj, "wifiCount") ?: wifiSize,
                btCount = readInt(obj, "btCount", "bluetoothCount") ?: btSize,
                eventCount = readInt(obj, "eventCount") ?: eventSize,
                isActive = readBoolean(obj, "isActive") ?: false,
                isBackground = readBoolean(obj, "isBackground") ?: false
            )
        }

        private fun parseWifiSnapshot(obj: Any): ParsedWifiSnapshot? {
            val bssid = readString(obj, "bssid", "macAddress", "address") ?: return null
            val rssi = readInt(obj, "rssiDbm", "rssi", "level") ?: return null
            return ParsedWifiSnapshot(
                timestampMs = readLong(obj, "timestampMs", "timestamp") ?: 0L,
                ssid = readString(obj, "ssid"),
                bssid = bssid,
                band = readString(obj, "band"),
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
                category = readString(obj, "category"),
                technology = readString(obj, "technology", "tech"),
                rssiDbm = readInt(obj, "rssiDbm", "rssi")
            )
        }

        private fun parseEvent(obj: Any): ParsedEvent? {
            val type = readString(obj, "type", "eventType") ?: return null
            val titlePt = readString(obj, "titlePt", "title") ?: ""
            val titleEn = readString(obj, "titleEn", "title") ?: titlePt
            val descPt = readString(obj, "descriptionPt", "description", "messagePt", "message") ?: titlePt
            val descEn = readString(obj, "descriptionEn", "description", "messageEn", "message") ?: titleEn
            val identifier = readString(obj, "identifier", "bssid", "address", "target") ?: ""
            return ParsedEvent(
                timestampMs = readLong(obj, "timestampMs", "timestamp") ?: 0L,
                type = type,
                identifier = identifier,
                enteredRange = readBoolean(obj, "enteredRange"),
                titlePt = titlePt,
                titleEn = titleEn,
                descriptionPt = descPt,
                descriptionEn = descEn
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

        private fun roundOneDecimal(value: Double): Double = (value * 10.0).roundToInt() / 10.0
    }
}
