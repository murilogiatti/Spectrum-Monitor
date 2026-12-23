package com.example.data.hardware

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.example.domain.engine.OuiDatabase
import com.example.domain.engine.WifiChannelMath
import com.example.domain.model.SignalSample
import com.example.domain.model.SsidGroup
import com.example.domain.model.WifiBand
import com.example.domain.model.WifiHardwareCapabilities
import com.example.domain.model.WifiNetwork
import com.example.domain.model.WifiSortOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Tracks Android's foreground Wi-Fi scan throttling limit: 4 calls per 2 minutes (120,000 ms).
 */
class ScanThrottleTracker(
    private val maxScansPerWindow: Int = 4,
    private val windowMs: Long = 120_000L,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val scanTimestamps = ArrayDeque<Long>()

    private fun prune(now: Long) {
        while (scanTimestamps.isNotEmpty() && now - scanTimestamps.first() >= windowMs) {
            scanTimestamps.removeFirst()
        }
    }

    fun remainingScans(): Int {
        val now = clock()
        prune(now)
        return (maxScansPerWindow - scanTimestamps.size).coerceAtLeast(0)
    }

    fun secondsUntilNextSlot(): Int {
        val now = clock()
        prune(now)
        if (scanTimestamps.size < maxScansPerWindow) return 0
        val oldest = scanTimestamps.first()
        val remainingMs = (windowMs - (now - oldest)).coerceAtLeast(0L)
        return ((remainingMs + 999L) / 1000L).toInt()
    }

    fun canScanNow(): Boolean = remainingScans() > 0

    fun recordScanAttempt(): Boolean {
        val now = clock()
        prune(now)
        if (scanTimestamps.size >= maxScansPerWindow) return false
        scanTimestamps.addLast(now)
        return true
    }
}

data class WifiScannerState(
    val networks: List<WifiNetwork> = emptyList(),
    val hardware: WifiHardwareCapabilities = WifiHardwareCapabilities(),
    val hasPermission: Boolean = false,
    val isScanning: Boolean = false,
    val lastUpdatedMs: Long = 0L,
    val lastScanSucceeded: Boolean = true,
    val isThrottled: Boolean = false,
    val remainingScansInWindow: Int = 4,
    val nextScanCooldownSec: Int = 0
)

class WifiScannerManager(
    private val context: Context,
    private val throttleTracker: ScanThrottleTracker = ScanThrottleTracker()
) {
    private val appContext = context.applicationContext
    private val wifiManager: WifiManager? =
        appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val connectivityManager: ConnectivityManager? =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _state = MutableStateFlow(WifiScannerState())
    val state: StateFlow<WifiScannerState> = _state.asStateFlow()

    // In-memory history per BSSID (bounded to 60 samples per AP for low RAM usage)
    private val firstSeenMap = mutableMapOf<String, Long>()
    private val rssiHistoryMap = mutableMapOf<String, ArrayDeque<SignalSample>>()
    private var receiverRegistered = false

    private val scanReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) {
                val updated = intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false)
                refreshCachedResults(scanSuccess = updated)
            }
        }
    }

    fun register() {
        if (!receiverRegistered) {
            val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(scanReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                appContext.registerReceiver(scanReceiver, filter)
            }
            receiverRegistered = true
        }
        updateHardwareAndPermissions()
        refreshCachedResults(scanSuccess = true)
    }

    fun unregister() {
        if (receiverRegistered) {
            runCatching { appContext.unregisterReceiver(scanReceiver) }
            receiverRegistered = false
        }
    }

    fun updateHardwareAndPermissions() {
        val hasHw = appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI)
        val hasPerm = PermissionHelper.hasWifiScanPermission(appContext)
        val wm = wifiManager
        val isEnabled = runCatching { wm?.isWifiEnabled == true }.getOrDefault(false)

        val caps = if (wm == null || !hasHw) {
            WifiHardwareCapabilities(hasWifiHardware = false, isWifiEnabled = false)
        } else {
            val supports5 = runCatching { wm.is5GHzBandSupported }.getOrNull()
            val supports6 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching { wm.is6GHzBandSupported }.getOrNull()
            } else null
            val supportsW6 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching { wm.isWifiStandardSupported(ScanResult.WIFI_STANDARD_11AX) }.getOrNull()
            } else null
            val supportsW7 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                runCatching { wm.isWifiStandardSupported(ScanResult.WIFI_STANDARD_11BE) }.getOrNull()
            } else null

            WifiHardwareCapabilities(
                hasWifiHardware = true,
                isWifiEnabled = isEnabled,
                supports5GHz = supports5,
                supports6GHz = supports6,
                supportsWifi6 = supportsW6,
                supportsWifi7 = supportsW7
            )
        }

        _state.value = _state.value.copy(
            hardware = caps,
            hasPermission = hasPerm,
            remainingScansInWindow = throttleTracker.remainingScans(),
            nextScanCooldownSec = throttleTracker.secondsUntilNextSlot(),
            isThrottled = !throttleTracker.canScanNow()
        )
    }

    /**
     * Triggers an active Wi-Fi scan if allowed by Android's 4-in-2-minute throttle budget.
     * Otherwise reuses cached results and exposes the cooldown timer.
     */
    @Suppress("DEPRECATION")
    fun requestScan(): Boolean {
        updateHardwareAndPermissions()
        val wm = wifiManager ?: return false
        if (!_state.value.hasPermission || !_state.value.hardware.isWifiEnabled) {
            return false
        }

        if (!throttleTracker.canScanNow()) {
            _state.value = _state.value.copy(
                isScanning = false,
                isThrottled = true,
                remainingScansInWindow = throttleTracker.remainingScans(),
                nextScanCooldownSec = throttleTracker.secondsUntilNextSlot()
            )
            refreshCachedResults(scanSuccess = false)
            return false
        }

        throttleTracker.recordScanAttempt()
        _state.value = _state.value.copy(
            isScanning = true,
            isThrottled = !throttleTracker.canScanNow(),
            remainingScansInWindow = throttleTracker.remainingScans(),
            nextScanCooldownSec = throttleTracker.secondsUntilNextSlot()
        )

        val started = runCatching { wm.startScan() }.getOrDefault(false)
        if (!started) {
            // OS throttled externally or rejected; refresh cached results gracefully
            refreshCachedResults(scanSuccess = false)
        }
        return started
    }

    @SuppressLint("MissingPermission")
    fun refreshCachedResults(scanSuccess: Boolean = true) {
        updateHardwareAndPermissions()
        val wm = wifiManager ?: return
        if (!_state.value.hasPermission) {
            _state.value = _state.value.copy(isScanning = false)
            return
        }

        val rawResults: List<ScanResult> = runCatching { wm.scanResults ?: emptyList() }
            .getOrDefault(emptyList())
        val connectedBssid = getConnectedBssid()
        val now = System.currentTimeMillis()

        val mapped = rawResults.mapNotNull { sr ->
            val bssid = sr.BSSID?.uppercase(Locale.US)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val rawSsid = extractSsid(sr)
            val isHidden = rawSsid.isBlank()
            val band = WifiChannelMath.frequencyToBand(sr.frequency)
            val primaryCh = WifiChannelMath.frequencyToChannel(sr.frequency)
            val widthMhz = WifiChannelMath.channelWidthCodeToMhz(sr.channelWidth)
            val (centerFreq, spanStart, spanEnd) = WifiChannelMath.computeFrequencySpan(
                primaryFreqMhz = sr.frequency,
                centerFreq0Mhz = sr.centerFreq0,
                channelWidthMhz = widthMhz
            )
            val centerCh = WifiChannelMath.frequencyToChannel(centerFreq).takeIf { it > 0 }
            val standard = WifiChannelMath.readScanResultStandard(sr, band)
            val security = WifiChannelMath.parseSecurity(sr.capabilities)
            val isRandomMac = OuiDatabase.isLocallyAdministeredMac(bssid)
            val manufacturer = OuiDatabase.lookupWifiManufacturer(bssid)

            val firstSeen = firstSeenMap.getOrPut(bssid) { now }
            val history = rssiHistoryMap.getOrPut(bssid) { ArrayDeque() }
            if (history.isEmpty() || now - history.last().timestampMs >= 2000L || history.last().rssiDbm != sr.level) {
                history.addLast(SignalSample(now, sr.level))
                while (history.size > 60) history.removeFirst()
            }

            WifiNetwork(
                bssid = bssid,
                ssid = rawSsid,
                isHidden = isHidden,
                manufacturer = manufacturer,
                isRandomizedMac = isRandomMac,
                frequencyMhz = sr.frequency,
                band = band,
                primaryChannel = primaryCh,
                centerChannel = centerCh,
                centerFreqMhz = centerFreq,
                channelWidthMhz = widthMhz,
                spanStartMhz = spanStart,
                spanEndMhz = spanEnd,
                isDfs = WifiChannelMath.isDfsChannel(band, primaryCh),
                rssiDbm = sr.level,
                qualityPercent = WifiChannelMath.rssiToQualityPercent(sr.level),
                standard = standard,
                security = security,
                capabilitiesRaw = sr.capabilities.orEmpty(),
                firstSeenMs = firstSeen,
                lastSeenMs = now,
                isConnected = connectedBssid != null && bssid.equals(connectedBssid, ignoreCase = true),
                rssiHistory = history.toList()
            )
        }.sortedByDescending { it.rssiDbm }

        _state.value = _state.value.copy(
            networks = mapped,
            isScanning = false,
            lastUpdatedMs = if (mapped.isNotEmpty() || scanSuccess) now else _state.value.lastUpdatedMs,
            lastScanSucceeded = scanSuccess,
            remainingScansInWindow = throttleTracker.remainingScans(),
            nextScanCooldownSec = throttleTracker.secondsUntilNextSlot(),
            isThrottled = !throttleTracker.canScanNow()
        )
    }

    @Suppress("DEPRECATION")
    private fun extractSsid(sr: ScanResult): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            sr.wifiSsid?.toString()?.trim('"')?.takeIf { it != "<unknown ssid>" }.orEmpty()
        } else {
            sr.SSID?.takeIf { it != "<unknown ssid>" }.orEmpty()
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun getConnectedBssid(): String? {
        if (!PermissionHelper.hasWifiScanPermission(appContext)) return null
        // Modern path on API 31+ via NetworkCapabilities.transportInfo
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val active = connectivityManager?.activeNetwork
            val caps = active?.let { connectivityManager?.getNetworkCapabilities(it) }
            val wifiInfo = caps?.transportInfo as? WifiInfo
            val bssid = wifiInfo?.bssid?.takeIf { it.isNotBlank() && it != "02:00:00:00:00:00" }
            if (bssid != null) return bssid.uppercase(Locale.US)
        }
        return runCatching {
            wifiManager?.connectionInfo?.bssid
                ?.takeIf { it.isNotBlank() && it != "02:00:00:00:00:00" }
                ?.uppercase(Locale.US)
        }.getOrNull()
    }

    companion object {
        fun sortNetworks(networks: List<WifiNetwork>, sortOption: WifiSortOption): List<WifiNetwork> {
            return when (sortOption) {
                WifiSortOption.SIGNAL_DESC -> networks.sortedByDescending { it.rssiDbm }
                WifiSortOption.FREQUENCY_ASC -> networks.sortedWith(compareBy({ it.frequencyMhz }, { -it.rssiDbm }))
                WifiSortOption.CHANNEL_ASC -> networks.sortedWith(compareBy({ it.band.ordinal }, { it.primaryChannel }, { -it.rssiDbm }))
                WifiSortOption.NAME_ASC -> networks.sortedWith(compareBy({ it.isHidden }, { it.ssid.lowercase(Locale.getDefault()) }, { -it.rssiDbm }))
                WifiSortOption.LAST_SEEN_DESC -> networks.sortedWith(compareByDescending<WifiNetwork> { it.lastSeenMs }.thenByDescending { it.rssiDbm })
            }
        }

        fun groupBySsid(networks: List<WifiNetwork>, hiddenLabel: String): List<SsidGroup> {
            return networks.groupBy { if (it.isHidden) "__HIDDEN__" else it.ssid }
                .map { (key, aps) ->
                    val sortedAps = aps.sortedByDescending { it.rssiDbm }
                    SsidGroup(
                        ssidKey = key,
                        displaySsid = if (key == "__HIDDEN__") hiddenLabel else key,
                        isHidden = key == "__HIDDEN__",
                        accessPoints = sortedAps,
                        strongestRssiDbm = sortedAps.maxOf { it.rssiDbm },
                        hasConnectedAp = sortedAps.any { it.isConnected }
                    )
                }
                .sortedByDescending { it.strongestRssiDbm }
        }
    }
}
