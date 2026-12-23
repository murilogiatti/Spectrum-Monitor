package com.example.domain.engine

import com.example.domain.model.CalculatorResult
import com.example.domain.model.NetworkTopology
import com.example.domain.model.TopologyEstimate

/**
 * Mathematical Wi-Fi & Ethernet local transfer performance estimator.
 *
 * - Shared channel/frequency model: R_combined = 1 / (1/R1 + 1/R2)
 * - Independent links (separate Wi-Fi bands, Wi-Fi + Ethernet, Ethernet + Ethernet):
 *   R_combined = min(R1, R2)
 *
 * All results are explicitly presented as mathematical estimates.
 */
object WifiPerformanceCalculator {

    fun calculate(
        phyAMbps: Double,
        phyBMbps: Double,
        wifiEfficiencyPercent: Int,
        ethernetEfficiencyPercent: Int = 94,
        ethernetLinkMbps: Double = 1000.0,
        fileSizeMB: Double,
        selectedTopology: NetworkTopology
    ): CalculatorResult {
        val rA = phyAMbps.coerceAtLeast(1.0)
        val rB = phyBMbps.coerceAtLeast(1.0)
        val wifiEff = (wifiEfficiencyPercent.coerceIn(10, 95)) / 100.0
        val ethEff = (ethernetEfficiencyPercent.coerceIn(50, 99)) / 100.0
        val fileMB = fileSizeMB.coerceAtLeast(1.0)

        val comparisons = NetworkTopology.entries.map { topo ->
            computeForTopology(
                topology = topo,
                rA = rA,
                rB = rB,
                wifiEff = wifiEff,
                ethEff = ethEff,
                ethLink = ethernetLinkMbps,
                fileSizeMB = fileMB
            )
        }

        val selected = comparisons.first { it.topology == selectedTopology }
        val recsPt = mutableListOf<String>()
        val recsEn = mutableListOf<String>()

        if (selectedTopology == NetworkTopology.SAME_WIFI_CHANNEL) {
            val indep = comparisons.first { it.topology == NetworkTopology.INDEPENDENT_WIFI_BANDS }
            val gainPercent = (((indep.estimatedRealMbps - selected.estimatedRealMbps) / selected.estimatedRealMbps.coerceAtLeast(0.1)) * 100.0).toInt()
            recsPt += "Compartilhar o mesmo canal Wi-Fi divide o tempo de ar entre envio e recepção (modelo 1/(1/R1 + 1/R2)). Separar os dispositivos em bandas independentes (ex.: 5 GHz e 6 GHz) pode elevar o throughput estimado em cerca de +$gainPercent%."
            recsEn += "Sharing the same Wi-Fi channel splits airtime between transmit and receive (1/(1/R1 + 1/R2) model). Moving devices to independent bands (e.g., 5 GHz and 6 GHz) could raise estimated throughput by roughly +$gainPercent%."
        }

        if (selectedTopology != NetworkTopology.BOTH_ETHERNET) {
            recsPt += "Conectar pelo menos o servidor/NAS ou computador principal via cabo Ethernet Gigabit elimina metade da contenção de rádio."
            recsEn += "Connecting at least the server/NAS or primary host via Gigabit Ethernet removes half of the wireless airtime contention."
        }

        val minPhy = minOf(rA, rB)
        if (minPhy < 300.0 && selectedTopology != NetworkTopology.BOTH_ETHERNET) {
            recsPt += "O enlace mais lento (${minPhy.toInt()} Mbps PHY) é o principal gargalo. Aproxime esse dispositivo do roteador ou utilize 5/6 GHz com 80 MHz."
            recsEn += "The slower link (${minPhy.toInt()} Mbps PHY) is the main bottleneck. Move that device closer to the router or switch to 5/6 GHz with 80 MHz width."
        }

        if (wifiEfficiencyPercent < 55) {
            recsPt += "Eficiência abaixo de 55% geralmente indica interferência co-canal, retransmissões ou múltiplos clientes ativos. Consulte a aba Recomendações de canais."
            recsEn += "Efficiency below 55% usually indicates co-channel interference, retries, or competing clients. Check the Channel Recommendations tab."
        }

        return CalculatorResult(
            selectedEstimate = selected,
            comparisons = comparisons,
            recommendationsPt = recsPt,
            recommendationsEn = recsEn
        )
    }

    private fun computeForTopology(
        topology: NetworkTopology,
        rA: Double,
        rB: Double,
        wifiEff: Double,
        ethEff: Double,
        ethLink: Double,
        fileSizeMB: Double
    ): TopologyEstimate {
        val theoreticalCombinedMbps: Double
        val estimatedRealMbps: Double

        when (topology) {
            NetworkTopology.SAME_WIFI_CHANNEL -> {
                // Exact formula requested: R = 1 / (1/R1 + 1/R2)
                theoreticalCombinedMbps = 1.0 / ((1.0 / rA) + (1.0 / rB))
                estimatedRealMbps = theoreticalCombinedMbps * wifiEff
            }
            NetworkTopology.INDEPENDENT_WIFI_BANDS -> {
                theoreticalCombinedMbps = minOf(rA, rB)
                estimatedRealMbps = minOf(rA * wifiEff, rB * wifiEff)
            }
            NetworkTopology.ONE_ETHERNET_ONE_WIFI -> {
                val wifiPhy = minOf(rA, rB)
                theoreticalCombinedMbps = minOf(ethLink, wifiPhy)
                estimatedRealMbps = minOf(ethLink * ethEff, wifiPhy * wifiEff)
            }
            NetworkTopology.BOTH_ETHERNET -> {
                theoreticalCombinedMbps = ethLink
                estimatedRealMbps = ethLink * ethEff
            }
        }

        val mbPerSec = WifiChannelMath.formatMbpsToMBps(estimatedRealMbps)
        val mibPerSec = WifiChannelMath.formatMbpsToMiBps(estimatedRealMbps)
        // fileSizeMB in decimal megabytes (1 MB = 8 megabits)
        val transferSeconds = if (mbPerSec > 0.0) fileSizeMB / mbPerSec else Double.POSITIVE_INFINITY

        return TopologyEstimate(
            topology = topology,
            theoreticalCombinedMbps = WifiChannelMath.roundOneDecimal(theoreticalCombinedMbps),
            estimatedRealMbps = WifiChannelMath.roundOneDecimal(estimatedRealMbps),
            estimatedRealMBps = WifiChannelMath.roundOneDecimal(mbPerSec),
            estimatedRealMiBps = WifiChannelMath.roundOneDecimal(mibPerSec),
            estimatedTransferSeconds = WifiChannelMath.roundOneDecimal(transferSeconds)
        )
    }
}
