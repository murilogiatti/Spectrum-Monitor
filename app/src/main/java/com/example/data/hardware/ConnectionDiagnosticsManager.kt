package com.example.data.hardware

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.example.domain.engine.OuiDatabase
import com.example.domain.engine.WifiChannelMath
import com.example.domain.model.ConnectionDiagnostics
import com.example.domain.model.ConnectionQualityPoint
import com.example.domain.model.LatencyStats
import com.example.domain.model.WifiBand
import com.example.domain.model.WifiNetwork
import com.example.domain.model.WifiStandard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale
import kotlin.math.abs

/**
 * Collects real current Wi-Fi connection telemetry using ConnectivityManager & WifiManager,
 * plus active local gateway latency, jitter, and packet loss probing.
 */
class ConnectionDiagnosticsManager(context: Context) {

    private val appContext = context.applicationContext
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val wifiManager =
        appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val qualityHistory = ArrayDeque<ConnectionQualityPoint>()
    private var lastLatencyStats: LatencyStats? = null

    private val _diagnostics = MutableStateFlow(
        ConnectionDiagnostics(
            isConnectedWifi = false,
            ssid = null,
            bssid = null,
            apManufacturer = null,
            localIpAddresses = emptyList(),
            gatewayIp = null,
            dnsServers = emptyList(),
            frequencyMhz = null,
            primaryChannel = null,
            band = WifiBand.UNKNOWN,
            channelWidthMhz = null,
            rssiDbm = null,
            qualityPercent = null,
            txLinkSpeedMbps = null,
            rxLinkSpeedMbps = null,
            maxSupportedTxMbps = null,
            maxSupportedRxMbps = null,
            wifiStandard = WifiStandard.UNKNOWN,
            latencyStats = null,
            qualityHistory = emptyList()
        )
    )
    val diagnostics: StateFlow<ConnectionDiagnostics> = _diagnostics.asStateFlow()

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun refresh(knownNetworks: List<WifiNetwork> = emptyList()) {
        val cm = connectivityManager ?: return
        val activeNetwork = cm.activeNetwork
        val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

        if (!isWifi) {
            _diagnostics.value = _diagnostics.value.copy(
                isConnectedWifi = false,
                ssid = null,
                bssid = null,
                apManufacturer = null,
                localIpAddresses = emptyList(),
                gatewayIp = null,
                dnsServers = emptyList(),
                frequencyMhz = null,
                primaryChannel = null,
                band = WifiBand.UNKNOWN,
                channelWidthMhz = null,
                rssiDbm = null,
                qualityPercent = null,
                txLinkSpeedMbps = null,
                rxLinkSpeedMbps = null,
                maxSupportedTxMbps = null,
                maxSupportedRxMbps = null,
                wifiStandard = WifiStandard.UNKNOWN
            )
            return
        }

        val linkProps: LinkProperties? = cm.getLinkProperties(activeNetwork)
        val localIps = linkProps?.linkAddresses?.mapNotNull { it.address?.hostAddress }.orEmpty()
        val gatewayIp = extractGatewayIp(linkProps)
        val dnsList = linkProps?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()

        val wifiInfo: WifiInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (caps.transportInfo as? WifiInfo) ?: runCatching { wifiManager?.connectionInfo }.getOrNull()
        } else {
            runCatching { wifiManager?.connectionInfo }.getOrNull()
        }

        val hasLocPerm = PermissionHelper.hasWifiScanPermission(appContext)
        val ssid = if (hasLocPerm) {
            wifiInfo?.ssid?.trim('"')?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
        } else null
        val bssid = if (hasLocPerm) {
            wifiInfo?.bssid?.uppercase(Locale.US)?.takeIf { it.isNotBlank() && it != "02:00:00:00:00:00" }
        } else null

        val freq = wifiInfo?.frequency?.takeIf { it > 0 }
        val band = freq?.let { WifiChannelMath.frequencyToBand(it) } ?: WifiBand.UNKNOWN
        val channel = freq?.let { WifiChannelMath.frequencyToChannel(it) }?.takeIf { it > 0 }
        val rssi = wifiInfo?.rssi?.takeIf { it in -127..0 }
        val quality = rssi?.let { WifiChannelMath.rssiToQualityPercent(it) }

        val txSpeed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            wifiInfo?.txLinkSpeedMbps?.takeIf { it > 0 } ?: wifiInfo?.linkSpeed?.takeIf { it > 0 }
        } else {
            wifiInfo?.linkSpeed?.takeIf { it > 0 }
        }
        val rxSpeed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            wifiInfo?.rxLinkSpeedMbps?.takeIf { it > 0 }
        } else null

        val maxTx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            wifiInfo?.maxSupportedTxLinkSpeedMbps?.takeIf { it > 0 }
        } else null
        val maxRx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            wifiInfo?.maxSupportedRxLinkSpeedMbps?.takeIf { it > 0 }
        } else null

        val standard = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wifiInfo != null) {
            WifiChannelMath.mapWifiStandard(wifiInfo.wifiStandard, band)
        } else {
            WifiStandard.UNKNOWN
        }

        // Cross-reference matched scan result for channel width when available
        val matchedAp = bssid?.let { b -> knownNetworks.firstOrNull { it.bssid.equals(b, ignoreCase = true) } }
        val widthMhz = matchedAp?.channelWidthMhz
        val manufacturer = bssid?.let { OuiDatabase.lookupWifiManufacturer(it) }

        val now = System.currentTimeMillis()
        if (rssi != null) {
            if (qualityHistory.isEmpty() || now - qualityHistory.last().timestampMs >= 2000L) {
                qualityHistory.addLast(
                    ConnectionQualityPoint(
                        timestampMs = now,
                        rssiDbm = rssi,
                        txMbps = txSpeed,
                        rxMbps = rxSpeed,
                        latencyMs = lastLatencyStats?.avgMs
                    )
                )
                while (qualityHistory.size > 60) qualityHistory.removeFirst()
            }
        }

        _diagnostics.value = ConnectionDiagnostics(
            isConnectedWifi = true,
            ssid = ssid,
            bssid = bssid,
            apManufacturer = manufacturer,
            localIpAddresses = localIps,
            gatewayIp = gatewayIp,
            dnsServers = dnsList,
            frequencyMhz = freq,
            primaryChannel = channel,
            band = band,
            channelWidthMhz = widthMhz,
            rssiDbm = rssi,
            qualityPercent = quality,
            txLinkSpeedMbps = txSpeed,
            rxLinkSpeedMbps = rxSpeed,
            maxSupportedTxMbps = maxTx,
            maxSupportedRxMbps = maxRx,
            wifiStandard = standard,
            latencyStats = lastLatencyStats,
            qualityHistory = qualityHistory.toList()
        )
    }

    @Suppress("DEPRECATION")
    private fun extractGatewayIp(linkProps: LinkProperties?): String? {
        val routeGateway = linkProps?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address && !it.gateway!!.isAnyLocalAddress }
            ?.gateway?.hostAddress
        if (!routeGateway.isNullOrBlank()) return routeGateway

        val anyGateway = linkProps?.routes
            ?.firstOrNull { it.gateway != null && !it.gateway!!.isAnyLocalAddress }
            ?.gateway?.hostAddress
        if (!anyGateway.isNullOrBlank()) return anyGateway

        // Fallback via DhcpInfo on older Android versions
        val gwInt = runCatching { wifiManager?.dhcpInfo?.gateway ?: 0 }.getOrDefault(0)
        if (gwInt != 0) {
            return "${gwInt and 0xFF}.${(gwInt shr 8) and 0xFF}.${(gwInt shr 16) and 0xFF}.${(gwInt shr 24) and 0xFF}"
        }
        return null
    }

    /**
     * Measures real latency, RFC-style jitter (mean absolute difference between consecutive RTTs),
     * and packet loss against a local host (default: gateway) using system ICMP ping with TCP fallback.
     */
    suspend fun measureLatency(
        host: String,
        samples: Int = 8,
        tcpFallbackPort: Int = 80
    ): LatencyStats = withContext(Dispatchers.IO) {
        val cleanHost = host.trim()
        val icmpStats = runIcmpPing(cleanHost, samples)
        val result = if (icmpStats != null && icmpStats.samplesReceived > 0) {
            icmpStats
        } else {
            runTcpConnectProbe(cleanHost, tcpFallbackPort, samples)
        }
        lastLatencyStats = result
        _diagnostics.value = _diagnostics.value.copy(latencyStats = result)
        result
    }

    private fun runIcmpPing(host: String, count: Int): LatencyStats? {
        return runCatching {
            val process = ProcessBuilder("/system/bin/ping", "-c", count.toString(), "-i", "0.25", "-W", "1", host)
                .redirectErrorStream(true)
                .start()

            val rtts = mutableListOf<Double>()
            val timeRegex = Regex("time=([0-9]+\\.?[0-9]*)\\s*ms")
            BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                var line = reader.readLine()
                while (line != null) {
                    timeRegex.find(line)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let { rtts.add(it) }
                    line = reader.readLine()
                }
            }
            process.waitFor()
            buildStatsFromRtts(host, count, rtts, "ICMP")
        }.getOrNull()
    }

    private fun runTcpConnectProbe(host: String, port: Int, count: Int): LatencyStats {
        val rtts = mutableListOf<Double>()
        repeat(count) {
            val startNs = System.nanoTime()
            val ok = runCatching {
                Socket().use { s ->
                    s.connect(InetSocketAddress(host, port), 1000)
                }
                true
            }.getOrDefault(false)
            if (ok) {
                val ms = (System.nanoTime() - startNs) / 1_000_000.0
                rtts.add(ms)
            }
            Thread.sleep(100)
        }
        return buildStatsFromRtts(host, count, rtts, "TCP:$port")
    }

    companion object {
        fun buildStatsFromRtts(
            host: String,
            sent: Int,
            rtts: List<Double>,
            method: String
        ): LatencyStats {
            val received = rtts.size
            val loss = if (sent > 0) ((sent - received).coerceAtLeast(0).toDouble() / sent.toDouble()) * 100.0 else 100.0
            val min = rtts.minOrNull()?.let { WifiChannelMath.roundOneDecimal(it) }
            val max = rtts.maxOrNull()?.let { WifiChannelMath.roundOneDecimal(it) }
            val avg = if (rtts.isNotEmpty()) WifiChannelMath.roundOneDecimal(rtts.average()) else null
            val jitter = if (rtts.size >= 2) {
                val diffs = (1 until rtts.size).map { abs(rtts[it] - rtts[it - 1]) }
                WifiChannelMath.roundOneDecimal(diffs.average())
            } else null

            return LatencyStats(
                targetHost = host,
                samplesSent = sent,
                samplesReceived = received,
                minMs = min,
                avgMs = avg,
                maxMs = max,
                jitterMs = jitter,
                packetLossPercent = WifiChannelMath.roundOneDecimal(loss),
                methodUsed = method,
                timestampMs = System.currentTimeMillis()
            )
        }
    }
}
