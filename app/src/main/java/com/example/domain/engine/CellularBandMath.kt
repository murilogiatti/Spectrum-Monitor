package com.example.domain.engine

import com.example.domain.model.ChannelGrade
import kotlin.math.roundToInt

/**
 * Pure 3GPP TS 36.101 (4G LTE EARFCN) and 3GPP TS 38.101 (5G NR NR-ARFCN) frequency & band math,
 * plus standard RSRP / RSRQ / SINR quality classification.
 */
object CellularBandMath {

    data class CellularBandFreq(
        val bandName: String,
        val frequencyMhz: Double
    )

    private data class LteBandSpec(
        val band: Int,
        val fDlLowMhz: Double,
        val nOffsDl: Int,
        val minEarfcn: Int,
        val maxEarfcn: Int
    )

    // Common global & Brazil (Anatel) 4G LTE FDD/TDD bands (3GPP TS 36.101)
    private val lteBands = listOf(
        LteBandSpec(1, 2110.0, 0, 0, 599),
        LteBandSpec(2, 1930.0, 600, 600, 1199),
        LteBandSpec(3, 1805.0, 1200, 1200, 1949),
        LteBandSpec(4, 2110.0, 1950, 1950, 2399),
        LteBandSpec(5, 869.0, 2400, 2400, 2649),
        LteBandSpec(7, 2620.0, 2750, 2750, 3449),
        LteBandSpec(8, 925.0, 3450, 3450, 3799),
        LteBandSpec(12, 729.0, 5010, 5010, 5179),
        LteBandSpec(13, 746.0, 5180, 5180, 5279),
        LteBandSpec(17, 734.0, 5730, 5730, 5849),
        LteBandSpec(20, 791.0, 6150, 6150, 6449),
        LteBandSpec(25, 1930.0, 8040, 8040, 8689),
        LteBandSpec(26, 859.0, 8690, 8690, 9039),
        LteBandSpec(28, 758.0, 9210, 9210, 9659),
        LteBandSpec(38, 2570.0, 37750, 37750, 38249),
        LteBandSpec(40, 2300.0, 38650, 38650, 39649),
        LteBandSpec(41, 2496.0, 39650, 39650, 41589),
        LteBandSpec(42, 3400.0, 41590, 41590, 43589),
        LteBandSpec(66, 2110.0, 66436, 66436, 67335),
        LteBandSpec(71, 617.0, 68586, 68586, 68935)
    )

    /**
     * Converts a 4G LTE Downlink EARFCN to its 3GPP Band (e.g., "B3", "B7", "B28") and frequency in MHz.
     */
    fun earfcnToBandAndFreq(earfcn: Int): CellularBandFreq? {
        if (earfcn < 0) return null
        val spec = lteBands.firstOrNull { earfcn in it.minEarfcn..it.maxEarfcn } ?: return null
        val freq = spec.fDlLowMhz + 0.1 * (earfcn - spec.nOffsDl)
        return CellularBandFreq("B${spec.band}", roundOneDecimal(freq))
    }

    /**
     * Converts a 5G NR-ARFCN to exact frequency in MHz using 3GPP TS 38.101-1/2 global frequency raster,
     * and maps common FR1/FR2 bands (including Brazil n78 3.5 GHz, n28 700 MHz, n40 2.3 GHz, n1, n3, n7, n41, n66, n71, n77, n258).
     */
    fun nrArfcnToBandAndFreq(nrarfcn: Int, reportedBands: IntArray = intArrayOf()): CellularBandFreq? {
        if (nrarfcn < 0 || nrarfcn > 3_279_165) return null
        val freqMhz = when {
            nrarfcn <= 599_999 -> nrarfcn * 0.005 // 0 - 3000 MHz (5 kHz raster)
            nrarfcn <= 2_016_666 -> 3000.0 + (nrarfcn - 600_000) * 0.015 // 3000 - 24250 MHz (15 kHz raster)
            else -> 24250.08 + (nrarfcn - 2_016_667) * 0.060 // 24250 - 100000 MHz (60 kHz raster)
        }
        val rounded = roundOneDecimal(freqMhz)

        val bandStr = if (reportedBands.isNotEmpty()) {
            reportedBands.joinToString("/") { "n$it" }
        } else {
            guessNrBandFromFreq(rounded)
        }
        return CellularBandFreq(bandStr, rounded)
    }

    private fun guessNrBandFromFreq(freqMhz: Double): String = when {
        freqMhz in 617.0..652.0 -> "n71"
        freqMhz in 758.0..803.0 -> "n28"
        freqMhz in 869.0..894.0 -> "n5"
        freqMhz in 925.0..960.0 -> "n8"
        freqMhz in 1805.0..1880.0 -> "n3"
        freqMhz in 1930.0..1990.0 -> "n2"
        freqMhz in 2110.0..2170.0 -> "n1"
        freqMhz in 2170.0..2200.0 -> "n66"
        freqMhz in 2300.0..2400.0 -> "n40"
        freqMhz in 2496.0..2690.0 -> "n41/n7"
        freqMhz in 3300.0..3800.0 -> "n78"
        freqMhz in 3800.0..4200.0 -> "n77"
        freqMhz in 24250.0..27500.0 -> "n258"
        freqMhz in 27500.0..28350.0 -> "n261"
        freqMhz in 37000.0..40000.0 -> "n260"
        else -> "NR"
    }

    /**
     * Standard 4G/5G RSRP quality grading (-80 dBm excellent, -90 good, -105 fair, < -105 weak).
     */
    fun gradeRsrp(rsrpDbm: Int?): ChannelGrade {
        if (rsrpDbm == null) return ChannelGrade.FAIR
        return when {
            rsrpDbm >= -85 -> ChannelGrade.EXCELLENT
            rsrpDbm >= -98 -> ChannelGrade.GOOD
            rsrpDbm >= -110 -> ChannelGrade.FAIR
            else -> ChannelGrade.CONGESTED
        }
    }

    fun rsrpToNormalized(rsrpDbm: Int?): Float {
        if (rsrpDbm == null) return 0f
        return ((rsrpDbm + 130f) / 70f).coerceIn(0f, 1f) // -130..-60 dBm
    }

    fun rsrqToNormalized(rsrqDb: Int?): Float {
        if (rsrqDb == null) return 0f
        return ((rsrqDb + 20f) / 17f).coerceIn(0f, 1f) // -20..-3 dB
    }

    fun sinrToNormalized(sinrDb: Int?): Float {
        if (sinrDb == null) return 0f
        return ((sinrDb + 10f) / 40f).coerceIn(0f, 1f) // -10..+30 dB
    }

    private fun roundOneDecimal(v: Double): Double = (v * 10.0).roundToInt() / 10.0
}
