package com.example.domain.engine

import android.net.wifi.ScanResult
import android.os.Build
import com.example.domain.model.WifiBand
import com.example.domain.model.WifiStandard
import kotlin.math.roundToInt

/**
 * Pure IEEE 802.11 frequency, channel, bandwidth, DFS, signal quality, standard, and security calculations.
 */
object WifiChannelMath {

    fun frequencyToBand(freqMhz: Int): WifiBand = when {
        freqMhz in 2400..2500 -> WifiBand.BAND_2_4_GHZ
        freqMhz in 5150..5925 -> WifiBand.BAND_5_GHZ
        freqMhz in 5926..7125 -> WifiBand.BAND_6_GHZ
        else -> WifiBand.UNKNOWN
    }

    fun frequencyToChannel(freqMhz: Int): Int {
        return when {
            freqMhz == 2484 -> 14
            freqMhz in 2412..2472 -> ((freqMhz - 2412) / 5) + 1
            freqMhz in 5170..5885 -> (freqMhz - 5000) / 5
            freqMhz == 5935 -> 2 // 6 GHz special channel 2
            freqMhz in 5955..7115 -> (freqMhz - 5950) / 5
            else -> 0
        }
    }

    fun channelToFrequency(band: WifiBand, channel: Int): Int {
        return when (band) {
            WifiBand.BAND_2_4_GHZ -> when (channel) {
                14 -> 2484
                in 1..13 -> 2407 + channel * 5
                else -> 0
            }
            WifiBand.BAND_5_GHZ -> if (channel in 32..177) 5000 + channel * 5 else 0
            WifiBand.BAND_6_GHZ -> when {
                channel == 2 -> 5935
                channel in 1..233 -> 5950 + channel * 5
                else -> 0
            }
            WifiBand.UNKNOWN -> 0
        }
    }

    /**
     * Identifies 5 GHz DFS channels (UNII-2A: 52-64, UNII-2C Extended: 100-144).
     */
    fun isDfsChannel(band: WifiBand, channel: Int): Boolean {
        if (band != WifiBand.BAND_5_GHZ) return false
        return channel in 52..64 || channel in 100..144
    }

    /**
     * Identifies 6 GHz Preferred Scanning Channels (PSC): 5, 21, 37, ..., 229.
     */
    fun is6GHzPscChannel(channel: Int): Boolean {
        return channel in 5..229 && (channel - 5) % 16 == 0
    }

    /**
     * Maps Android ScanResult.channelWidth constant to MHz.
     * Returns null when not available or unrecognized.
     */
    fun channelWidthCodeToMhz(channelWidthCode: Int): Int? {
        return when (channelWidthCode) {
            ScanResult.CHANNEL_WIDTH_20MHZ -> 20
            ScanResult.CHANNEL_WIDTH_40MHZ -> 40
            ScanResult.CHANNEL_WIDTH_80MHZ -> 80
            ScanResult.CHANNEL_WIDTH_160MHZ -> 160
            ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160
            5 -> 320 // ScanResult.CHANNEL_WIDTH_320MHZ (API 33+)
            else -> null
        }
    }

    /**
     * Computes effective center frequency and frequency span [startMhz, endMhz] for plotting and overlap analysis.
     */
    fun computeFrequencySpan(
        primaryFreqMhz: Int,
        centerFreq0Mhz: Int,
        channelWidthMhz: Int?
    ): Triple<Int, Int, Int> {
        val effectiveWidth = channelWidthMhz ?: 20
        val center = when {
            effectiveWidth == 20 -> primaryFreqMhz
            centerFreq0Mhz > 0 -> centerFreq0Mhz
            else -> primaryFreqMhz
        }
        val half = effectiveWidth / 2
        return Triple(center, center - half, center + half)
    }

    /**
     * Standard RSSI-to-percentage quality curve (-100 dBm -> 0%, -50 dBm and above -> 100%).
     */
    fun rssiToQualityPercent(rssiDbm: Int): Int {
        return when {
            rssiDbm <= -100 -> 0
            rssiDbm >= -50 -> 100
            else -> (2 * (rssiDbm + 100)).coerceIn(0, 100)
        }
    }

    /**
     * Maps Android ScanResult.wifiStandard (API 30+) to WifiStandard enum, accounting for 6 GHz -> Wi-Fi 6E.
     */
    fun mapWifiStandard(standardCode: Int?, band: WifiBand): WifiStandard {
        return when (standardCode) {
            1 -> WifiStandard.LEGACY // WIFI_STANDARD_LEGACY
            4 -> WifiStandard.WIFI_4 // WIFI_STANDARD_11N
            5 -> WifiStandard.WIFI_5 // WIFI_STANDARD_11AC
            6 -> if (band == WifiBand.BAND_6_GHZ) WifiStandard.WIFI_6E else WifiStandard.WIFI_6 // WIFI_STANDARD_11AX
            8 -> WifiStandard.WIFI_7 // WIFI_STANDARD_11BE (API 33+)
            else -> WifiStandard.UNKNOWN
        }
    }

    fun readScanResultStandard(scanResult: ScanResult, band: WifiBand): WifiStandard {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            mapWifiStandard(scanResult.wifiStandard, band)
        } else {
            WifiStandard.UNKNOWN
        }
    }

    /**
     * Parses security protocols from ScanResult.capabilities string accurately.
     */
    fun parseSecurity(capabilities: String?): String {
        if (capabilities.isNullOrBlank()) return "Open"
        val caps = capabilities.uppercase()
        val hasWpa3Sae = caps.contains("SAE")
        val hasWpa3Eap = caps.contains("EAP_WPA3") || caps.contains("SUITE_B_192")
        val hasWpa2 = caps.contains("WPA2") || caps.contains("RSN")
        val hasWpa1 = caps.contains("[WPA-")
        val hasEap = caps.contains("EAP")
        val hasOwe = caps.contains("OWE")
        val hasWep = caps.contains("WEP")

        return when {
            hasWpa3Sae && hasWpa2 -> "WPA2/WPA3-SAE"
            hasWpa3Sae -> "WPA3-SAE"
            hasWpa3Eap -> "WPA3-Enterprise"
            hasWpa2 && hasEap -> "WPA2-Enterprise"
            hasWpa2 && hasWpa1 -> "WPA/WPA2-PSK"
            hasWpa2 -> "WPA2-PSK"
            hasWpa1 && hasEap -> "WPA-Enterprise"
            hasWpa1 -> "WPA-PSK"
            hasOwe -> "OWE (Enhanced Open)"
            hasWep -> "WEP (Inseguro)"
            else -> "Aberta (Open)"
        }
    }

    /**
     * Computes overlap ratio [0.0..1.0] between two spectral intervals [startA, endA] and [startB, endB].
     */
    fun spectralOverlapFraction(startA: Int, endA: Int, startB: Int, endB: Int): Double {
        val widthA = (endA - startA).coerceAtLeast(1)
        val overlap = (minOf(endA, endB) - maxOf(startA, startB)).coerceAtLeast(0)
        return (overlap.toDouble() / widthA.toDouble()).coerceIn(0.0, 1.0)
    }

    /**
     * Computes standard deviation of RSSI samples for historical signal stability scoring.
     */
    fun rssiStdDev(samples: List<Int>): Double {
        if (samples.size < 2) return 0.0
        val mean = samples.average()
        val variance = samples.map { (it - mean) * (it - mean) }.average()
        return kotlin.math.sqrt(variance)
    }

    fun formatMbpsToMBps(mbps: Double): Double = mbps / 8.0
    fun formatMbpsToMiBps(mbps: Double): Double = mbps / 8.388608
    fun roundOneDecimal(value: Double): Double = (value * 10.0).roundToInt() / 10.0
}
