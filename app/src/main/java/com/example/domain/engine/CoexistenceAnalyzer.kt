package com.example.domain.engine

import com.example.domain.model.BluetoothDeviceInfo
import com.example.domain.model.BluetoothTech
import com.example.domain.model.ChannelGrade
import com.example.domain.model.CoexistenceSummary
import com.example.domain.model.WifiBand
import com.example.domain.model.WifiNetwork

/**
 * Analyzes potential Wi-Fi 2.4 GHz + Bluetooth Classic + BLE coexistence conditions.
 * Never simulates live Bluetooth hopping channels or fabricates RF interference metrics.
 */
object CoexistenceAnalyzer {

    fun analyze(
        wifiNetworks: List<WifiNetwork>,
        btDevices: List<BluetoothDeviceInfo>
    ): CoexistenceSummary {
        val wifi24 = wifiNetworks.filter { it.band == WifiBand.BAND_2_4_GHZ }
        val wifi24Strong = wifi24.count { it.rssiDbm >= -70 }
        val wifi24Wide = wifi24.count { (it.channelWidthMhz ?: 20) >= 40 }

        val classicDevices = btDevices.filter {
            it.technology == BluetoothTech.CLASSIC || it.technology == BluetoothTech.DUAL
        }
        val bleDevices = btDevices.filter {
            it.technology == BluetoothTech.BLE || it.technology == BluetoothTech.DUAL
        }
        val btStrong = btDevices.count { (it.rssiDbm ?: -100) >= -65 }

        val totalPressure = (wifi24Strong * 2.0) + (wifi24Wide * 2.5) + (btStrong * 1.2) + (btDevices.size * 0.35)
        val riskLevel = when {
            totalPressure < 3.0 -> ChannelGrade.EXCELLENT
            totalPressure < 7.0 -> ChannelGrade.GOOD
            totalPressure < 13.0 -> ChannelGrade.FAIR
            else -> ChannelGrade.CONGESTED
        }

        val findingsPt = mutableListOf<String>()
        val findingsEn = mutableListOf<String>()
        val recsPt = mutableListOf<String>()
        val recsEn = mutableListOf<String>()

        findingsPt += "Detectadas ${wifi24.size} rede(s) Wi-Fi em 2,4 GHz ($wifi24Strong com sinal ≥ -70 dBm), ${classicDevices.size} dispositivo(s) Bluetooth Classic/Dual e ${bleDevices.size} dispositivo(s) BLE."
        findingsEn += "Detected ${wifi24.size} 2.4 GHz Wi-Fi network(s) ($wifi24Strong with RSSI ≥ -70 dBm), ${classicDevices.size} Bluetooth Classic/Dual device(s), and ${bleDevices.size} BLE device(s)."

        if (wifi24Wide > 0) {
            findingsPt += "$wifi24Wide rede(s) Wi-Fi em 2,4 GHz utilizam largura de 40 MHz, reduzindo o espaço livre para salto adaptativo (AFH) do Bluetooth e canais de advertising BLE."
            findingsEn += "$wifi24Wide 2.4 GHz Wi-Fi network(s) use 40 MHz channel width, leaving less clear spectrum for Bluetooth Adaptive Frequency Hopping (AFH) and BLE advertising channels."
        }

        if (btStrong > 0) {
            findingsPt += "$btStrong dispositivo(s) Bluetooth com sinal próximo (≥ -65 dBm) podem compartilhar o mesmo rádio/antena de 2,4 GHz ou competir por tempo de ar se estiverem transmitindo áudio/dados."
            findingsEn += "$btStrong nearby Bluetooth device(s) (RSSI ≥ -65 dBm) may share 2.4 GHz airtime or device radio coexistence slots during active audio/data transfers."
        }

        // Actionable recommendations grounded in IEEE 802.11 / Bluetooth coexistence engineering
        recsPt += "Priorize a banda de 5 GHz ou 6 GHz no Wi-Fi para dispositivos de alto tráfego (streaming, videochamadas e downloads), eliminando conflito direto com Bluetooth."
        recsEn += "Prefer 5 GHz or 6 GHz Wi-Fi for high-throughput devices (streaming, video calls, downloads) to eliminate direct contention with Bluetooth."

        recsPt += "Mantenha a largura de canal em 20 MHz na banda de 2,4 GHz e utilize canais 1, 6 ou 11, preservando os canais de advertising BLE (37: 2402 MHz, 38: 2426 MHz, 39: 2480 MHz)."
        recsEn += "Keep 2.4 GHz Wi-Fi channel width at 20 MHz on channels 1, 6, or 11 to minimize overlap with BLE primary advertising channels (37: 2402 MHz, 38: 2426 MHz, 39: 2480 MHz)."

        if (btStrong >= 2 || wifi24Strong >= 4) {
            recsPt += "Se houver falhas em áudio Bluetooth (A2DP) durante downloads em 2,4 GHz, afaste o roteador de periféricos Bluetooth ou mude o cliente para 5 GHz."
            recsEn += "If Bluetooth audio (A2DP) stutters during 2.4 GHz downloads, increase physical separation from the router or move the client to 5 GHz."
        }

        return CoexistenceSummary(
            wifi24Count = wifi24.size,
            wifi24StrongCount = wifi24Strong,
            wifi24WideChannelCount = wifi24Wide,
            btClassicCount = classicDevices.size,
            bleCount = bleDevices.size,
            btStrongCount = btStrong,
            riskLevel = riskLevel,
            findingsPt = findingsPt,
            findingsEn = findingsEn,
            recommendationsPt = recsPt,
            recommendationsEn = recsEn
        )
    }
}
