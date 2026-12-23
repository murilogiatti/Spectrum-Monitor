package com.example

import com.example.data.db.BluetoothObservationEntity
import com.example.data.db.MonitoringSessionEntity
import com.example.data.db.WifiObservationEntity
import com.example.data.export.ReportExporter
import com.example.data.hardware.ConnectionDiagnosticsManager
import com.example.data.hardware.ScanThrottleTracker
import com.example.data.repository.SpectrumRepository
import com.example.domain.engine.ChannelRecommendationEngine
import com.example.domain.engine.CoexistenceAnalyzer
import com.example.domain.engine.OuiDatabase
import com.example.domain.engine.WifiChannelMath
import com.example.domain.engine.WifiPerformanceCalculator
import com.example.domain.model.BluetoothAddressType
import com.example.domain.model.BluetoothCategory
import com.example.domain.model.BluetoothDeviceInfo
import com.example.domain.model.BluetoothTech
import com.example.domain.model.BondStatus
import com.example.domain.model.NetworkTopology
import com.example.domain.model.RegulatoryDomain
import com.example.domain.model.SignalSample
import com.example.domain.model.WifiBand
import com.example.domain.model.WifiHardwareCapabilities
import com.example.domain.model.WifiNetwork
import com.example.domain.model.WifiStandard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpectrumAlgorithmsUnitTest {

    @Test
    fun `wifi frequency channel band and DFS calculations are accurate`() {
        // 2.4 GHz
        assertEquals(WifiBand.BAND_2_4_GHZ, WifiChannelMath.frequencyToBand(2412))
        assertEquals(1, WifiChannelMath.frequencyToChannel(2412))
        assertEquals(6, WifiChannelMath.frequencyToChannel(2437))
        assertEquals(11, WifiChannelMath.frequencyToChannel(2462))
        assertEquals(14, WifiChannelMath.frequencyToChannel(2484))
        assertEquals(2437, WifiChannelMath.channelToFrequency(WifiBand.BAND_2_4_GHZ, 6))
        assertFalse(WifiChannelMath.isDfsChannel(WifiBand.BAND_2_4_GHZ, 6))

        // 5 GHz & DFS
        assertEquals(WifiBand.BAND_5_GHZ, WifiChannelMath.frequencyToBand(5180))
        assertEquals(36, WifiChannelMath.frequencyToChannel(5180))
        assertEquals(100, WifiChannelMath.frequencyToChannel(5500))
        assertFalse(WifiChannelMath.isDfsChannel(WifiBand.BAND_5_GHZ, 36))
        assertTrue(WifiChannelMath.isDfsChannel(WifiBand.BAND_5_GHZ, 52))
        assertTrue(WifiChannelMath.isDfsChannel(WifiBand.BAND_5_GHZ, 100))
        assertTrue(WifiChannelMath.isDfsChannel(WifiBand.BAND_5_GHZ, 144))
        assertFalse(WifiChannelMath.isDfsChannel(WifiBand.BAND_5_GHZ, 149))

        // 6 GHz & PSC
        assertEquals(WifiBand.BAND_6_GHZ, WifiChannelMath.frequencyToBand(5975))
        assertEquals(5, WifiChannelMath.frequencyToChannel(5975))
        assertEquals(37, WifiChannelMath.frequencyToChannel(6135))
        assertTrue(WifiChannelMath.is6GHzPscChannel(5))
        assertTrue(WifiChannelMath.is6GHzPscChannel(37))
        assertFalse(WifiChannelMath.is6GHzPscChannel(9))

        // Bandwidth span (80 MHz centered at 5210 -> 5170..5250)
        val (center, start, end) = WifiChannelMath.computeFrequencySpan(5180, 5210, 80)
        assertEquals(5210, center)
        assertEquals(5170, start)
        assertEquals(5250, end)

        // Wi-Fi 6 vs 6E vs 7
        assertEquals(WifiStandard.WIFI_6, WifiChannelMath.mapWifiStandard(6, WifiBand.BAND_5_GHZ))
        assertEquals(WifiStandard.WIFI_6E, WifiChannelMath.mapWifiStandard(6, WifiBand.BAND_6_GHZ))
        assertEquals(WifiStandard.WIFI_7, WifiChannelMath.mapWifiStandard(8, WifiBand.BAND_6_GHZ))

        // RSSI quality
        assertEquals(0, WifiChannelMath.rssiToQualityPercent(-100))
        assertEquals(50, WifiChannelMath.rssiToQualityPercent(-75))
        assertEquals(100, WifiChannelMath.rssiToQualityPercent(-45))

        // Security parser
        assertEquals("WPA2/WPA3-SAE", WifiChannelMath.parseSecurity("[WPA2-PSK-CCMP][RSN-PSK+SAE-CCMP][ESS]"))
        assertEquals("WPA3-SAE", WifiChannelMath.parseSecurity("[SAE-CCMP][ESS]"))
        assertEquals("WPA2-PSK", WifiChannelMath.parseSecurity("[WPA2-PSK-CCMP][ESS]"))
        assertEquals("Aberta (Open)", WifiChannelMath.parseSecurity("[ESS]"))
    }

    @Test
    fun `oui lookup handles known vendors, randomized macs, and anonymization`() {
        assertEquals("Ubiquiti", OuiDatabase.lookupWifiManufacturer("04:18:D6:11:22:33"))
        assertEquals("TP-Link", OuiDatabase.lookupWifiManufacturer("14:CC:20:AA:BB:CC"))

        // Locally administered MAC (bit 0x02 set in first octet: 0xDA = 11011010)
        assertTrue(OuiDatabase.isLocallyAdministeredMac("DA:11:22:33:44:55"))
        assertNull(OuiDatabase.lookupWifiManufacturer("DA:11:22:33:44:55"))

        // BLE random address classification
        assertEquals(BluetoothAddressType.RESOLVABLE_PRIVATE, OuiDatabase.classifyBluetoothAddress("5A:22:33:44:55:66", isBle = true))
        assertEquals(BluetoothAddressType.STATIC_RANDOM, OuiDatabase.classifyBluetoothAddress("C2:22:33:44:55:66", isBle = true))
        assertEquals("Apple", OuiDatabase.lookupBluetoothManufacturer("5A:22:33:44:55:66", listOf(0x004C), isBle = true))

        // Deterministic anonymization
        val anon1 = OuiDatabase.anonymizeAddress("04:18:D6:11:22:33")
        val anon2 = OuiDatabase.anonymizeAddress("04:18:d6:11:22:33")
        assertEquals(anon1, anon2)
        assertTrue(anon1.startsWith("ANON:"))
        assertNotEquals("04:18:D6:11:22:33", anon1)
    }

    @Test
    fun `channel recommender weights strong signal heavier than multiple very weak signals`() {
        val now = 1_000_000L
        // Channel 1 has ONE very strong AP (-42 dBm)
        val strongOnCh1 = listOf(fakeWifi("04:18:D6:00:00:01", 2412, 1, -42, now))
        // Channel 11 has FIVE very weak distant APs (-90 dBm)
        val weakOnCh11 = (1..5).map { i ->
            fakeWifi("14:CC:20:00:00:0$i", 2462, 11, -90, now)
        }

        val recs = ChannelRecommendationEngine.recommendForBand(
            band = WifiBand.BAND_2_4_GHZ,
            networks = strongOnCh1 + weakOnCh11,
            domain = RegulatoryDomain.BR,
            hardware = WifiHardwareCapabilities(hasWifiHardware = true, isWifiEnabled = true, supports5GHz = true, supports6GHz = false)
        )

        val ch1Score = recs.first { it.channel == 1 }.score
        val ch11Score = recs.first { it.channel == 11 }.score
        assertTrue("Expected Ch 11 ($ch11Score) with 5 weak APs to score higher than Ch 1 ($ch1Score) with 1 strong -42 dBm AP", ch11Score > ch1Score)

        // Unsupported 6 GHz hardware must return empty recommendations
        val recs6 = ChannelRecommendationEngine.recommendForBand(
            band = WifiBand.BAND_6_GHZ,
            networks = emptyList(),
            domain = RegulatoryDomain.BR,
            hardware = WifiHardwareCapabilities(supports6GHz = false)
        )
        assertTrue(recs6.isEmpty())

        // Regulatory domain check: US allows 1..11, BR allows 1..13
        assertEquals(11, ChannelRecommendationEngine.allowedChannels(WifiBand.BAND_2_4_GHZ, RegulatoryDomain.US).size)
        assertEquals(13, ChannelRecommendationEngine.allowedChannels(WifiBand.BAND_2_4_GHZ, RegulatoryDomain.BR).size)
    }

    @Test
    fun `wifi performance calculator implements exact shared channel and independent formulas`() {
        // R1 = 600 Mbps, R2 = 300 Mbps -> Shared channel theoretical R = 1 / (1/600 + 1/300) = 200.0 Mbps
        val shared = WifiPerformanceCalculator.calculate(
            phyAMbps = 600.0,
            phyBMbps = 300.0,
            wifiEfficiencyPercent = 50,
            fileSizeMB = 100.0,
            selectedTopology = NetworkTopology.SAME_WIFI_CHANNEL
        )
        assertEquals(200.0, shared.selectedEstimate.theoreticalCombinedMbps, 0.1)
        assertEquals(100.0, shared.selectedEstimate.estimatedRealMbps, 0.1)
        assertEquals(12.5, shared.selectedEstimate.estimatedRealMBps, 0.1)
        assertEquals(8.0, shared.selectedEstimate.estimatedTransferSeconds, 0.1)

        // Independent bands: theoretical = min(600, 300) = 300.0 Mbps
        val indep = shared.comparisons.first { it.topology == NetworkTopology.INDEPENDENT_WIFI_BANDS }
        assertEquals(300.0, indep.theoreticalCombinedMbps, 0.1)
        assertEquals(150.0, indep.estimatedRealMbps, 0.1)
    }

    @Test
    fun `scan throttle tracker enforces android 4 scans per 2 minute window`() {
        var fakeNow = 10_000L
        val tracker = ScanThrottleTracker(maxScansPerWindow = 4, windowMs = 120_000L, clock = { fakeNow })

        assertEquals(4, tracker.remainingScans())
        assertTrue(tracker.recordScanAttempt())
        assertTrue(tracker.recordScanAttempt())
        assertTrue(tracker.recordScanAttempt())
        assertTrue(tracker.recordScanAttempt())
        assertEquals(0, tracker.remainingScans())
        assertFalse(tracker.canScanNow())
        assertFalse(tracker.recordScanAttempt())
        assertTrue(tracker.secondsUntilNextSlot() in 119..120)

        // Advance past 2-minute window
        fakeNow += 121_000L
        assertEquals(4, tracker.remainingScans())
        assertTrue(tracker.canScanNow())
    }

    @Test
    fun `coexistence analyzer and latency stats compute accurately`() {
        val now = 2_000_000L
        val wifi = listOf(fakeWifi("04:18:D6:AA:BB:CC", 2437, 6, -55, now, width = 40))
        val bt = listOf(
            BluetoothDeviceInfo(
                address = "5A:11:22:33:44:55",
                addressType = BluetoothAddressType.RESOLVABLE_PRIVATE,
                isRandomizedAddress = true,
                name = null,
                deviceTypeLabel = null,
                manufacturer = "Apple",
                category = BluetoothCategory.HEADPHONES,
                rssiDbm = -58,
                txPowerDbm = null,
                technology = BluetoothTech.BLE,
                serviceUuids = emptyList(),
                advertisingDataSummary = null,
                bondStatus = BondStatus.NONE,
                firstSeenMs = now,
                lastSeenMs = now,
                rssiHistory = listOf(SignalSample(now, -58))
            )
        )
        val coex = CoexistenceAnalyzer.analyze(wifi, bt)
        assertEquals(1, coex.wifi24Count)
        assertEquals(1, coex.wifi24WideChannelCount)
        assertEquals(1, coex.bleCount)
        assertTrue(coex.recommendationsPt.isNotEmpty())

        val latency = ConnectionDiagnosticsManager.buildStatsFromRtts("192.168.1.1", 4, listOf(2.0, 4.0, 2.0), "ICMP")
        assertEquals(25.0, latency.packetLossPercent, 0.1)
        assertEquals(2.0, latency.jitterMs ?: 0.0, 0.1)
    }

    @Test
    fun `session analytics and csv json export honor mac anonymization`() {
        val session = MonitoringSessionEntity(1L, "Sala", "Casa", 1000L, 200_000L, 10, false, false)
        val wifiObs = listOf(
            WifiObservationEntity(1, 1L, "04:18:D6:11:22:33", "MinhaRede", "Ubiquiti", "5 GHz", 5180, 36, 42, 80, -60, "Wi-Fi 6", "WPA3-SAE", 1000L),
            WifiObservationEntity(2, 1L, "04:18:D6:11:22:33", "MinhaRede", "Ubiquiti", "5 GHz", 5220, 44, 42, 40, -50, "Wi-Fi 6", "WPA3-SAE", 50_000L)
        )
        val btObs = listOf(
            BluetoothObservationEntity(1, 1L, "AA:BB:CC:DD:EE:FF", false, "Fone", "Sony", "HEADPHONES", "Classic", -70, null, "BONDED", "", 2000L)
        )
        val analytics = SpectrumRepository.computeAnalytics(session, wifiObs, btObs)
        assertEquals(1, analytics.channelChangesCount)
        assertEquals(1, analytics.widthChangesCount)
        assertEquals(-60, analytics.wifiSummaries.first().minRssi)
        assertEquals(-50, analytics.wifiSummaries.first().maxRssi)

        val csvAnon = ReportExporter.buildCsv(analytics, anonymizeMac = true)
        assertFalse(csvAnon.contains("04:18:D6:11:22:33"))
        assertTrue(csvAnon.contains("ANON:"))

        val jsonPlain = ReportExporter.buildJson(analytics, anonymizeMac = false)
        assertTrue(jsonPlain.contains("04:18:D6:11:22:33"))
        assertTrue(jsonPlain.contains("MinhaRede"))
    }

    private fun fakeWifi(
        bssid: String,
        freq: Int,
        ch: Int,
        rssi: Int,
        now: Long,
        width: Int = 20
    ): WifiNetwork {
        val band = WifiChannelMath.frequencyToBand(freq)
        return WifiNetwork(
            bssid = bssid,
            ssid = "Net_$ch",
            isHidden = false,
            manufacturer = OuiDatabase.lookupWifiManufacturer(bssid),
            isRandomizedMac = false,
            frequencyMhz = freq,
            band = band,
            primaryChannel = ch,
            centerChannel = ch,
            centerFreqMhz = freq,
            channelWidthMhz = width,
            spanStartMhz = freq - width / 2,
            spanEndMhz = freq + width / 2,
            isDfs = WifiChannelMath.isDfsChannel(band, ch),
            rssiDbm = rssi,
            qualityPercent = WifiChannelMath.rssiToQualityPercent(rssi),
            standard = WifiStandard.WIFI_6,
            security = "WPA2-PSK",
            capabilitiesRaw = "[WPA2-PSK-CCMP]",
            firstSeenMs = now,
            lastSeenMs = now,
            isConnected = false,
            rssiHistory = listOf(SignalSample(now, rssi))
        )
    }
}
