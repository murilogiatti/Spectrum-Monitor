package com.example.data.repository

import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Aggregated Wi-Fi, Bluetooth, and event analytics computed for a monitoring session.
 * Used by HistoryScreen and ReportExporter (CSV / JSON / PDF).
 */
data class SessionAnalytics(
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

    data class WifiSnapshotInput(
        val ssid: String,
        val bssid: String,
        val band: String,
        val primaryChannel: Int,
        val rssiDbm: Int,
        val isConnected: Boolean = false,
        val timestampMs: Long = 0L
    )

    data class BluetoothSnapshotInput(
        val name: String?,
        val address: String,
        val technology: String,
        val rssiDbm: Int?,
        val timestampMs: Long = 0L
    )

    data class SessionEventInput(
        val type: String,
        val timestampMs: Long,
        val titlePt: String,
        val titleEn: String
    )

    companion object {
        /**
         * Computes full Wi-Fi, Bluetooth, and event session analytics from snapshot and event records.
         */
        fun compute(
            wifiSnapshots: List<WifiSnapshotInput>,
            bluetoothSnapshots: List<BluetoothSnapshotInput>,
            sessionEvents: List<SessionEventInput>
        ): SessionAnalytics {
            val eventAnalytics = computeEvents(sessionEvents)
            val wifiAnalytics = computeWifi(wifiSnapshots, sessionEvents, eventAnalytics)
            val btAnalytics = computeBluetooth(bluetoothSnapshots, eventAnalytics)
            return SessionAnalytics(
                wifi = wifiAnalytics,
                bluetooth = btAnalytics,
                events = eventAnalytics
            )
        }

        private fun computeEvents(events: List<SessionEventInput>): EventAnalytics {
            if (events.isEmpty()) return EventAnalytics()
            var wifiConnected = 0
            var wifiDisconnected = 0
            var btNew = 0
            var btLost = 0
            var channelChange = 0

            events.forEach { ev ->
                when (ev.type.uppercase()) {
                    "WIFI_CONNECTED", "CONNECTED" -> wifiConnected++
                    "WIFI_DISCONNECTED", "DISCONNECTED" -> wifiDisconnected++
                    "BT_NEW_DEVICE", "BLUETOOTH_NEW", "BT_FOUND" -> btNew++
                    "BT_LOST_DEVICE", "BLUETOOTH_LOST", "BT_LOST" -> btLost++
                    "CHANNEL_CHANGE", "WIFI_CHANNEL_CHANGE" -> channelChange++
                }
            }

            val latest = events.maxByOrNull { it.timestampMs }?.let {
                SessionEventHighlight(
                    timestampMs = it.timestampMs,
                    titlePt = it.titlePt,
                    titleEn = it.titleEn
                )
            }

            return EventAnalytics(
                totalEvents = events.size,
                wifiConnectedCount = wifiConnected,
                wifiDisconnectedCount = wifiDisconnected,
                btNewDeviceCount = btNew,
                btLostDeviceCount = btLost,
                channelChangeCount = channelChange,
                latestEvent = latest
            )
        }

        private fun computeWifi(
            snapshots: List<WifiSnapshotInput>,
            events: List<SessionEventInput>,
            eventAnalytics: EventAnalytics
        ): WifiAnalytics {
            if (snapshots.isEmpty()) {
                return WifiAnalytics(
                    roamingCount = events.count { it.type.uppercase().contains("ROAM") },
                    disconnectCount = eventAnalytics.wifiDisconnectedCount
                )
            }

            val rssis = snapshots.map { it.rssiDbm }
            val avgRssi = roundOneDecimal(rssis.average())
            val minRssi = rssis.minOrNull()
            val maxRssi = rssis.maxOrNull()

            val mean = rssis.average()
            val variance = rssis.map { (it - mean).pow(2) }.average()
            val stdDev = roundOneDecimal(sqrt(variance))

            val strongest = snapshots.maxByOrNull { it.rssiDbm }?.let {
                WifiNetworkHighlight(
                    ssid = it.ssid.ifBlank { "<Hidden>" },
                    bssid = it.bssid,
                    rssiDbm = it.rssiDbm
                )
            }
            val weakest = snapshots.minByOrNull { it.rssiDbm }?.let {
                WifiNetworkHighlight(
                    ssid = it.ssid.ifBlank { "<Hidden>" },
                    bssid = it.bssid,
                    rssiDbm = it.rssiDbm
                )
            }

            val dominantBand = snapshots.groupingBy { it.band }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key

            val channelDistribution = snapshots.groupingBy { it.primaryChannel }
                .eachCount()
                .toSortedMap()

            val dominantChannel = channelDistribution.maxByOrNull { it.value }?.key
            val uniquePerChannel = snapshots.groupBy { it.primaryChannel }
                .mapValues { (_, list) -> list.map { it.bssid }.distinct().size }
            val mostCongestedEntry = uniquePerChannel.maxByOrNull { it.value }

            val connectedOrdered = snapshots.filter { it.isConnected }.sortedBy { it.timestampMs }
            var inferredRoams = 0
            for (i in 1 until connectedOrdered.size) {
                if (connectedOrdered[i].bssid != connectedOrdered[i - 1].bssid) {
                    inferredRoams++
                }
            }
            val roamingCount = maxOf(
                inferredRoams,
                events.count { it.type.uppercase().contains("ROAM") }
            )
            val disconnectCount = eventAnalytics.wifiDisconnectedCount

            val stabilityPenalty = (stdDev * 4.0) +
                (disconnectCount * 12.0) +
                (roamingCount * 6.0) +
                (eventAnalytics.channelChangeCount * 5.0)
            val stabilityScore = (100.0 - stabilityPenalty).roundToInt().coerceIn(0, 100)

            val topNetworks = snapshots.groupBy { it.bssid }
                .map { (bssid, list) ->
                    val name = list.lastOrNull { it.ssid.isNotBlank() }?.ssid ?: "<Hidden>"
                    WifiTopNetwork(
                        ssid = name,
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
                uniqueSsids = snapshots.map { it.ssid.ifBlank { "<Hidden>" } }.distinct().size,
                avgRssiDbm = avgRssi,
                minRssiDbm = minRssi,
                maxRssiDbm = maxRssi,
                strongestNetwork = strongest,
                weakestNetwork = weakest,
                dominantBand = dominantBand,
                dominantChannel = dominantChannel,
                channelDistribution = channelDistribution,
                mostCongestedChannel = mostCongestedEntry?.key,
                mostCongestedChannelCount = mostCongestedEntry?.value ?: 0,
                roamingCount = roamingCount,
                disconnectCount = disconnectCount,
                rssiStdDev = stdDev,
                stabilityScore = stabilityScore,
                topNetworks = topNetworks
            )
        }

        private fun computeBluetooth(
            snapshots: List<BluetoothSnapshotInput>,
            eventAnalytics: EventAnalytics
        ): BluetoothAnalytics {
            if (snapshots.isEmpty()) {
                return BluetoothAnalytics(
                    newDeviceEvents = eventAnalytics.btNewDeviceCount,
                    lostDeviceEvents = eventAnalytics.btLostDeviceCount
                )
            }

            val byAddress = snapshots.groupBy { it.address }
            val uniqueCount = byAddress.size
            val classicCount = byAddress.values.count { list ->
                list.any { it.technology.contains("CLASSIC", ignoreCase = true) }
            }
            val bleCount = byAddress.values.count { list ->
                list.any { it.technology.contains("BLE", ignoreCase = true) || it.technology.contains("LE", ignoreCase = true) }
            }

            val validRssis = snapshots.mapNotNull { it.rssiDbm }
            val avgRssi = if (validRssis.isNotEmpty()) roundOneDecimal(validRssis.average()) else null

            val strongest = snapshots.filter { it.rssiDbm != null }
                .maxByOrNull { it.rssiDbm!! }
                ?.let {
                    BluetoothDeviceHighlight(
                        name = it.name,
                        address = it.address,
                        rssiDbm = it.rssiDbm!!
                    )
                }

            val topDevices = byAddress.map { (address, list) ->
                val devRssis = list.mapNotNull { it.rssiDbm }
                val devAvg = if (devRssis.isNotEmpty()) roundOneDecimal(devRssis.average()) else -100.0
                BluetoothTopDevice(
                    name = list.lastOrNull { !it.name.isNullOrBlank() }?.name,
                    address = address,
                    samples = list.size,
                    avgRssiDbm = devAvg
                )
            }
                .sortedWith(compareByDescending<BluetoothTopDevice> { it.samples }.thenByDescending { it.avgRssiDbm })
                .take(8)

            return BluetoothAnalytics(
                totalSnapshots = snapshots.size,
                uniqueDevices = uniqueCount,
                classicCount = classicCount,
                bleCount = bleCount,
                avgRssiDbm = avgRssi,
                strongestDevice = strongest,
                topDevices = topDevices,
                newDeviceEvents = eventAnalytics.btNewDeviceCount,
                lostDeviceEvents = eventAnalytics.btLostDeviceCount
            )
        }

        private fun roundOneDecimal(value: Double): Double = (value * 10.0).roundToInt() / 10.0
    }
}
