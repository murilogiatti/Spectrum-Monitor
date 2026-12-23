package com.example.domain.engine

import com.example.domain.model.ChannelGrade
import com.example.domain.model.ChannelRecommendation
import com.example.domain.model.RegulatoryDomain
import com.example.domain.model.WifiBand
import com.example.domain.model.WifiHardwareCapabilities
import com.example.domain.model.WifiNetwork
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Deterministic local RF channel & bandwidth recommendation engine (zero AI).
 *
 * Weights competing networks by RF power (strong signals carry exponentially higher weight
 * than many weak distant signals), spectral overlap (including adjacent-channel leakage on 2.4 GHz),
 * bandwidth width, historical RSSI instability, regulatory domain rules, DFS constraints,
 * and device hardware support.
 *
 * Explicitly differentiates estimated interference from measured airtime occupancy.
 */
object ChannelRecommendationEngine {

    fun allowedChannels(band: WifiBand, domain: RegulatoryDomain): List<Int> {
        return when (band) {
            WifiBand.BAND_2_4_GHZ -> when (domain) {
                RegulatoryDomain.US -> (1..11).toList()
                RegulatoryDomain.BR, RegulatoryDomain.EU -> (1..13).toList()
                RegulatoryDomain.JP -> (1..14).toList()
            }
            WifiBand.BAND_5_GHZ -> when (domain) {
                RegulatoryDomain.BR, RegulatoryDomain.US -> listOf(
                    36, 40, 44, 48,
                    52, 56, 60, 64,
                    100, 104, 108, 112, 116, 120, 124, 128, 132, 136, 140, 144,
                    149, 153, 157, 161, 165
                )
                RegulatoryDomain.EU -> listOf(
                    36, 40, 44, 48,
                    52, 56, 60, 64,
                    100, 104, 108, 112, 116, 120, 124, 128, 132, 136, 140
                )
                RegulatoryDomain.JP -> listOf(
                    36, 40, 44, 48,
                    52, 56, 60, 64,
                    100, 104, 108, 112, 116, 120, 124, 128, 132, 136, 140, 144
                )
            }
            WifiBand.BAND_6_GHZ -> when (domain) {
                // PSC (Preferred Scanning Channels) for fast discovery in 6 GHz
                RegulatoryDomain.BR, RegulatoryDomain.US -> listOf(
                    5, 21, 37, 53, 69, 85, 101, 117, 133, 149, 165, 181, 197, 213, 229
                )
                RegulatoryDomain.EU, RegulatoryDomain.JP -> listOf(
                    5, 21, 37, 53, 69, 85
                )
            }
            WifiBand.UNKNOWN -> emptyList()
        }
    }

    fun recommendForBand(
        band: WifiBand,
        networks: List<WifiNetwork>,
        domain: RegulatoryDomain,
        hardware: WifiHardwareCapabilities,
        excludeConnectedBssid: String? = null
    ): List<ChannelRecommendation> {
        if (band == WifiBand.BAND_5_GHZ && hardware.supports5GHz == false) return emptyList()
        if (band == WifiBand.BAND_6_GHZ && hardware.supports6GHz == false) return emptyList()

        val candidates = allowedChannels(band, domain)
        if (candidates.isEmpty()) return emptyList()

        // Filter to same band and optionally ignore own currently connected AP so we evaluate environment fairly
        val peers = networks.filter {
            it.band == band && (excludeConnectedBssid == null || !it.bssid.equals(excludeConnectedBssid, ignoreCase = true))
        }

        // For 2.4 GHz, evaluate primary non-overlapping channels first (1, 6, 11, or 13 in BR/EU) plus others
        val defaultWidth = when (band) {
            WifiBand.BAND_2_4_GHZ -> 20
            WifiBand.BAND_5_GHZ -> 80
            WifiBand.BAND_6_GHZ -> 160
            WifiBand.UNKNOWN -> 20
        }

        return candidates.map { ch ->
            val centerFreq = WifiChannelMath.channelToFrequency(band, ch)
            val isDfs = WifiChannelMath.isDfsChannel(band, ch)
            val evalWidth = selectOptimalWidth(band, ch, centerFreq, peers, defaultWidth)
            val candStart = centerFreq - (evalWidth / 2)
            val candEnd = centerFreq + (evalWidth / 2)

            var interferenceSum = 0.0
            var stabilityPenaltySum = 0.0
            var overlappingCount = 0
            var strongestRssi: Int? = null

            for (ap in peers) {
                val overlap = computeOverlapWeight(band, ch, candStart, candEnd, ap)
                if (overlap <= 0.0) continue

                overlappingCount++
                if (strongestRssi == null || ap.rssiDbm > strongestRssi) {
                    strongestRssi = ap.rssiDbm
                }

                // Power-weighted RSSI factor:
                // -40 dBm -> 10^(60/20) = 1000
                // -60 dBm -> 10^(40/20) = 100
                // -80 dBm -> 10^(20/20) = 10
                // -92 dBm -> 10^(8/20)  = 2.5
                // So one strong -50 dBm AP outweighs 10+ distant -85 dBm APs!
                val clampedRssi = ap.rssiDbm.coerceIn(-100, -25)
                val powerWeight = 10.0.pow((clampedRssi + 100.0) / 20.0) / 100.0 // normalized ~0.01..56.2

                // Adjacent-channel interference on 2.4 GHz causes non-decoded noise (worse than co-channel CSMA/CA)
                val aciPenalty = if (band == WifiBand.BAND_2_4_GHZ && ap.primaryChannel != ch && overlap > 0.0) {
                    1.35
                } else {
                    1.0
                }

                // Wider competing channels consume more aggregate spectrum opportunities
                val widthFactor = when (ap.channelWidthMhz ?: 20) {
                    320 -> 1.35
                    160 -> 1.25
                    80 -> 1.15
                    40 -> 1.08
                    else -> 1.0
                }

                interferenceSum += powerWeight * overlap * aciPenalty * widthFactor

                // Historical signal volatility penalty (fluctuating strong interferers degrade link adaptation)
                val stdDev = WifiChannelMath.rssiStdDev(ap.rssiHistory.map { it.rssiDbm })
                if (stdDev > 4.0 && clampedRssi > -80) {
                    stabilityPenaltySum += (stdDev / 10.0) * overlap
                }
            }

            // Slight structural penalty for non-canonical 2.4 GHz channels (other than 1, 6, 11)
            val nonCanonicalPenalty = if (band == WifiBand.BAND_2_4_GHZ && ch !in listOf(1, 6, 11)) 0.8 else 0.0
            // Slight usability penalty for DFS channels (radar CAC wait / potential channel switch)
            val dfsPenalty = if (isDfs) 0.45 else 0.0

            val totalLoad = interferenceSum + stabilityPenaltySum + nonCanonicalPenalty + dfsPenalty
            val rawScore = (100.0 / (1.0 + 0.42 * totalLoad)).roundToInt().coerceIn(0, 100)

            val grade = when {
                rawScore >= 75 -> ChannelGrade.EXCELLENT
                rawScore >= 52 -> ChannelGrade.GOOD
                rawScore >= 30 -> ChannelGrade.FAIR
                else -> ChannelGrade.CONGESTED
            }

            val (reasonPt, reasonEn) = buildJustification(
                band = band,
                channel = ch,
                overlappingCount = overlappingCount,
                strongestRssi = strongestRssi,
                isDfs = isDfs,
                grade = grade,
                interferenceSum = interferenceSum
            )
            val (widthPt, widthEn) = buildWidthTradeoff(band, evalWidth, overlappingCount)

            ChannelRecommendation(
                band = band,
                channel = ch,
                centerFreqMhz = centerFreq,
                recommendedWidthMhz = evalWidth,
                grade = grade,
                score = rawScore,
                overlappingNetworkCount = overlappingCount,
                strongestInterfererDbm = strongestRssi,
                isDfs = isDfs,
                interferenceIndex = WifiChannelMath.roundOneDecimal(interferenceSum),
                stabilityPenalty = WifiChannelMath.roundOneDecimal(stabilityPenaltySum),
                reasonPt = reasonPt,
                reasonEn = reasonEn,
                widthTradeoffPt = widthPt,
                widthTradeoffEn = widthEn
            )
        }.sortedWith(
            compareByDescending<ChannelRecommendation> { it.score }
                .thenBy { it.isDfs }
                .thenBy { it.channel }
        )
    }

    private fun computeOverlapWeight(
        band: WifiBand,
        candidateChannel: Int,
        candStartMhz: Int,
        candEndMhz: Int,
        ap: WifiNetwork
    ): Double {
        val exactOverlap = WifiChannelMath.spectralOverlapFraction(
            candStartMhz, candEndMhz, ap.spanStartMhz, ap.spanEndMhz
        )
        if (exactOverlap > 0.0) return exactOverlap

        // On 2.4 GHz, 22 MHz DSSS/OFDM skirts slightly overlap channels separated by up to 4 channels
        if (band == WifiBand.BAND_2_4_GHZ) {
            val delta = kotlin.math.abs(candidateChannel - ap.primaryChannel)
            return when (delta) {
                0 -> 1.0
                1 -> 0.80
                2 -> 0.55
                3 -> 0.30
                4 -> 0.12
                else -> 0.0
            }
        }
        return 0.0
    }

    private fun selectOptimalWidth(
        band: WifiBand,
        channel: Int,
        centerFreq: Int,
        peers: List<WifiNetwork>,
        preferredWidth: Int
    ): Int {
        return when (band) {
            WifiBand.BAND_2_4_GHZ -> {
                // 40 MHz on 2.4 GHz is only reasonable if virtually zero neighboring networks exist
                if (peers.isEmpty()) 40 else 20
            }
            WifiBand.BAND_5_GHZ -> {
                if (channel == 165) return 20
                val strongNeighbors80 = peers.count {
                    it.rssiDbm > -75 && WifiChannelMath.spectralOverlapFraction(
                        centerFreq - 40, centerFreq + 40, it.spanStartMhz, it.spanEndMhz
                    ) > 0.0
                }
                when {
                    strongNeighbors80 == 0 && preferredWidth >= 80 -> 80
                    strongNeighbors80 <= 2 -> 40
                    else -> 20
                }
            }
            WifiBand.BAND_6_GHZ -> {
                val strongNeighbors160 = peers.count {
                    it.rssiDbm > -75 && WifiChannelMath.spectralOverlapFraction(
                        centerFreq - 80, centerFreq + 80, it.spanStartMhz, it.spanEndMhz
                    ) > 0.0
                }
                if (strongNeighbors160 == 0) 160 else 80
            }
            WifiBand.UNKNOWN -> 20
        }
    }

    private fun buildJustification(
        band: WifiBand,
        channel: Int,
        overlappingCount: Int,
        strongestRssi: Int?,
        isDfs: Boolean,
        grade: ChannelGrade,
        interferenceSum: Double
    ): Pair<String, String> {
        val dfsNotePt = if (isDfs) " Canal DFS: exige verificação de radar (CAC) e pode mudar automaticamente se houver radar." else ""
        val dfsNoteEn = if (isDfs) " DFS channel: requires radar check (CAC) and may switch if radar is detected." else ""

        if (overlappingCount == 0) {
            val pt = "Nenhuma rede concorrente detectada neste canal (${band.label}, Ch $channel). Interferência estimada mínima (ocupação real de airtime não mensurável pelo Android).$dfsNotePt"
            val en = "No competing networks detected on this channel (${band.label}, Ch $channel). Minimal estimated interference (actual airtime occupancy is not measurable via Android APIs).$dfsNoteEn"
            return pt to en
        }

        val strongStr = strongestRssi?.let { "$it dBm" } ?: "N/A"
        val nonCanonicalPt = if (band == WifiBand.BAND_2_4_GHZ && channel !in listOf(1, 6, 11)) {
            " Canal intermediário sujeito a sobreposição parcial com canais 1/6/11."
        } else ""
        val nonCanonicalEn = if (band == WifiBand.BAND_2_4_GHZ && channel !in listOf(1, 6, 11)) {
            " Intermediate channel prone to partial overlap with channels 1/6/11."
        } else ""

        val pt = when (grade) {
            ChannelGrade.EXCELLENT ->
                "$overlappingCount rede(s) fraca(s) ou distante(s) (pico $strongStr). Baixa interferência estimada; excelente estabilidade esperada.$nonCanonicalPt$dfsNotePt"
            ChannelGrade.GOOD ->
                "$overlappingCount rede(s) sobreposta(s) (pico $strongStr, índice ${WifiChannelMath.roundOneDecimal(interferenceSum)}). Boa opção com interferência estimada moderada.$nonCanonicalPt$dfsNotePt"
            ChannelGrade.FAIR ->
                "$overlappingCount rede(s) competindo (sinal mais forte $strongStr). Interferência estimada relevante — pode reduzir throughput se houver tráfego ativo.$nonCanonicalPt$dfsNotePt"
            ChannelGrade.CONGESTED ->
                "$overlappingCount rede(s) com forte sobreposição (sinal mais forte $strongStr). Alta interferência estimada por proximidade de sinais (não mede tráfego instantâneo).$nonCanonicalPt$dfsNotePt"
        }

        val en = when (grade) {
            ChannelGrade.EXCELLENT ->
                "$overlappingCount weak/distant network(s) (peak $strongStr). Low estimated interference; strong expected stability.$nonCanonicalEn$dfsNoteEn"
            ChannelGrade.GOOD ->
                "$overlappingCount overlapping network(s) (peak $strongStr, index ${WifiChannelMath.roundOneDecimal(interferenceSum)}). Good option with moderate estimated interference.$nonCanonicalEn$dfsNoteEn"
            ChannelGrade.FAIR ->
                "$overlappingCount competing network(s) (strongest $strongStr). Noticeable estimated interference — throughput may drop when peers are active.$nonCanonicalEn$dfsNoteEn"
            ChannelGrade.CONGESTED ->
                "$overlappingCount network(s) with strong overlap (strongest $strongStr). High estimated RF interference from strong neighboring beacons (not live airtime traffic).$nonCanonicalEn$dfsNoteEn"
        }
        return pt to en
    }

    private fun buildWidthTradeoff(band: WifiBand, widthMhz: Int, overlappingCount: Int): Pair<String, String> {
        return when (band) {
            WifiBand.BAND_2_4_GHZ -> {
                if (widthMhz == 20) {
                    "20 MHz recomendado em 2,4 GHz para evitar sobreposição destrutiva com redes vizinhas e Bluetooth." to
                        "20 MHz recommended on 2.4 GHz to prevent destructive overlap with neighboring networks and Bluetooth."
                } else {
                    "40 MHz dobra a taxa PHY, mas reduz canais livres em 2,4 GHz; volte para 20 MHz se surgir interferência." to
                        "40 MHz doubles PHY rate, but leaves fewer clear 2.4 GHz channels; revert to 20 MHz if interference appears."
                }
            }
            WifiBand.BAND_5_GHZ -> when (widthMhz) {
                80 -> "80 MHz oferece ótimo equilíbrio entre velocidade e alcance em 5 GHz (3 dB menos sensibilidade que 40 MHz)." to
                    "80 MHz offers a strong balance between throughput and range on 5 GHz (3 dB less sensitivity than 40 MHz)."
                40 -> "40 MHz reduz colisões com $overlappingCount rede(s) vizinha(s) mantendo boa estabilidade." to
                    "40 MHz reduces overlap with $overlappingCount neighboring network(s) while keeping solid stability."
                else -> "20 MHz maximiza estabilidade e penetração em ambientes densos em troca de menor velocidade máxima." to
                    "20 MHz maximizes stability and range in dense environments in exchange for lower peak speed."
            }
            WifiBand.BAND_6_GHZ -> {
                if (widthMhz >= 160) {
                    "160 MHz aproveita o espectro amplo de 6 GHz para altas taxas, ideal para distâncias curtas a médias." to
                        "160 MHz leverages wide 6 GHz spectrum for high throughput, ideal at short to medium range."
                } else {
                    "80 MHz melhora a margem sinal-ruído (+3 dB vs 160 MHz) mantendo baixa latência em 6 GHz." to
                        "80 MHz improves SNR margin (+3 dB vs 160 MHz) while keeping low latency on 6 GHz."
                }
            }
            WifiBand.UNKNOWN -> "" to ""
        }
    }
}
