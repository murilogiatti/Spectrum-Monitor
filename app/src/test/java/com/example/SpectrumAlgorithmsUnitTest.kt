package com.example

import com.example.data.hardware.ConnectionDiagnosticsManager
import com.example.data.hardware.ScanThrottleTracker
import com.example.domain.engine.CellularBandMath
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
import com.example.domain.model.ChannelGrade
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
import org.junit.Assert.assertNotNull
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
    fun `cellular 4G LTE EARFCN and 5G NR-ARFCN band math and RSRP grading are accurate`() {
        // LTE B3 (1800 MHz): EARFCN 1300 -> 1805 + 0.1 * 100 = 1815.0 MHz
        val b3 = CellularBandMath.earfcnToBandAndFreq(1300)
        assertNotNull(b3)
        assertEquals("B3", b3!!.bandName)
        assertEquals(1815.0, b3.frequencyMhz, 0.05)

        // LTE B7 (2600 MHz): EARFCN 2850 -> 2620 + 0.1 * 100 = 2630.0 MHz
        val b7 = CellularBandMath.earfcnToBandAndFreq(2850)
        assertNotNull(b7)
        assertEquals("B7", b7!!.bandName)
        assertEquals(2630.0, b7.frequencyMhz, 0.05)

        // LTE B28 (700 MHz APT Brazil): EARFCN 9410 -> 758 + 0.1 * 200 = 778.0 MHz
        val b28 = CellularBandMath.earfcnToBandAndFreq(9410)
        assertNotNull(b28)
        assertEquals("B28", b28!!.bandName)
        assertEquals(778.0, b28.frequencyMhz, 0.05)

        // 5G NR n78 (3500 MHz Brazil): NR-ARFCN 633334 -> 3000 + 33334 * 0.015 = 3500.0 MHz
        val n78 = CellularBandMath.nrArfcnToBandAndFreq(633334)
        assertNotNull(n78)
        assertEquals("n78", n78!!.bandName)
        assertEquals(3500.0, n78.frequencyMhz, 0.1)

        // 5G NR n28 (700 MHz): NR-ARFCN 154000 -> 770.0 MHz
        val n28 = CellularBandMath.nrArfcnToBandAndFreq(154000)
        assertNotNull(n28)
        assertEquals("n28", n28!!.bandName)
        assertEquals(770.0, n28.frequencyMhz, 0.1)

        // 5G NR FR2 mmWave n258 (26 GHz)
        val n258 = CellularBandMath.nrArfcnToBandAndFreq(2054167)
        assertNotNull(n258)
        assertEquals("n258", n258!!.bandName)
        assertTrue(n258.frequencyMhz > 26000.0)

        // RSRP grading & normalization
        assertEquals(ChannelGrade.EXCELLENT, CellularBandMath.gradeRsrp(-78))
        assertEquals(ChannelGrade.GOOD, CellularBandMath.gradeRsrp(-92))
        assertEquals(ChannelGrade.FAIR, CellularBandMath.gradeRsrp(-106))
        assertEquals(ChannelGrade.CONGESTED, CellularBandMath.gradeRsrp(-118))
        assertEquals(1.0f, CellularBandMath.rsrpToNormalized(-60), 0.01f)
        assertEquals(0.0f, CellularBandMath.rsrpToNormalized(-130), 0.01f)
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
    fun `session analytics calculate aggregates wifi bt channel changes and range events`() {
        val session = com.example.data.db.MonitoringSessionEntity(
            id = 1L,
            name = "Escritório 5G",
            environmentTag = "Escritório",
            startTimeMs = 1000L,
            endTimeMs = 61000L,
            durationMs = 60000L,
            wifiCount = 3,
            btCount = 3,
            eventCount = 2
        )
        val wifiSnaps = listOf(
            com.example.data.db.WifiSnapshotEntity(
                sessionId = 1L,
                timestampMs = 1000L,
                ssid = "Office5G",
                bssid = "04:18:D6:00:00:01",
                band = "5 GHz",
                primaryChannel = 36,
                channelWidthMhz = 80,
                rssiDbm = -52,
                isConnected = true,
                manufacturer = null
            ),
            com.example.data.db.WifiSnapshotEntity(
                sessionId = 1L,
                timestampMs = 5000L,
                ssid = "Office5G",
                bssid = "04:18:D6:00:00:01",
                band = "5 GHz",
                primaryChannel = 44,
                channelWidthMhz = 40,
                rssiDbm = -64,
                isConnected = true,
                manufacturer = null
            ),
            com.example.data.db.WifiSnapshotEntity(
                sessionId = 1L,
                timestampMs = 8000L,
                ssid = "Guest24",
                bssid = "14:CC:20:00:00:03",
                band = "2,4 GHz",
                primaryChannel = 6,
                channelWidthMhz = 20,
                rssiDbm = -80,
                isConnected = false,
                manufacturer = "TP-Link"
            )
        )
        val btSnaps = listOf(
            com.example.data.db.BluetoothSnapshotEntity(
                sessionId = 1L,
                timestampMs = 1500L,
                address = "04:18:D6:11:22:33",
                name = "Headset",
                category = "HEADPHONES",
                manufacturer = "Sony",
                technology = "Classic",
                rssiDbm = -58,
                isRandomized = false
            ),
            com.example.data.db.BluetoothSnapshotEntity(
                sessionId = 1L,
                timestampMs = 3500L,
                address = "04:18:D6:11:22:33",
                name = "Headset",
                category = "HEADPHONES",
                manufacturer = "Sony",
                technology = "Classic",
                rssiDbm = -62,
                isRandomized = false
            ),
            com.example.data.db.BluetoothSnapshotEntity(
                sessionId = 1L,
                timestampMs = 4000L,
                address = "5A:11:22:33:44:55",
                name = null,
                category = "SMARTWATCH",
                manufacturer = "Apple",
                technology = "BLE",
                rssiDbm = null,
                isRandomized = true
            )
        )
        val events = listOf(
            com.example.data.db.SessionEventEntity(
                sessionId = 1L,
                timestampMs = 1500L,
                type = "BT_NEW_DEVICE",
                titlePt = "Headset",
                titleEn = "Headset",
                descriptionPt = "Dispositivo entrou no alcance",
                descriptionEn = "Device entered range",
                identifier = "04:18:D6:11:22:33"
            ),
            com.example.data.db.SessionEventEntity(
                sessionId = 1L,
                timestampMs = 9000L,
                type = "BT_LOST_DEVICE",
                titlePt = "Watch",
                titleEn = "Watch",
                descriptionPt = "Dispositivo saiu do alcance",
                descriptionEn = "Device left range",
                identifier = "5A:11:22:33:44:55"
            )
        )

        val analytics = com.example.data.repository.SessionAnalytics.calculate(session, wifiSnaps, btSnaps, events)

        assertEquals(1L, analytics.session.id)
        assertEquals("Escritório 5G", analytics.session.name)
        assertEquals("Escritório", analytics.session.environmentTag)
        assertEquals(1000L, analytics.session.startTimeMs)
        assertEquals(61000L, analytics.session.endTimeMs)
        assertEquals(60000L, analytics.session.durationMs)
        assertEquals(15, analytics.session.configuredDurationMin)
        assertFalse(analytics.session.backgroundMonitoring)
        assertFalse(analytics.session.anonymizeMacs)
        assertEquals("", analytics.session.notes)
        assertEquals(2, analytics.wifiSummaries.size)

        val connectedAp = analytics.wifiSummaries.first()
        assertEquals("04:18:D6:00:00:01", connectedAp.bssid)
        assertEquals("Office5G", connectedAp.ssid)
        assertEquals("Ubiquiti", connectedAp.manufacturer)
        assertEquals("5 GHz", connectedAp.band)
        assertTrue(connectedAp.isConnected)
        assertFalse(connectedAp.isRandomized)
        assertEquals(-64, connectedAp.minRssi)
        assertEquals(-58, connectedAp.avgRssi)
        assertEquals(-52, connectedAp.maxRssi)
        assertEquals(2, connectedAp.sampleCount)
        assertEquals(setOf(36, 44), connectedAp.channelsObserved)
        assertEquals(setOf(40, 80), connectedAp.widthsObserved)
        assertFalse(analytics.wifiSummaries[1].isConnected)
        assertEquals(1, analytics.channelChangesCount)
        assertEquals(1, analytics.widthChangesCount)

        assertEquals(2, analytics.btSummaries.size)
        val btFirst = analytics.btSummaries.first()
        assertEquals("04:18:D6:11:22:33", btFirst.address)
        assertEquals("Headset", btFirst.name)
        assertEquals("Sony", btFirst.manufacturer)
        assertEquals("HEADPHONES", btFirst.category)
        assertEquals("Classic", btFirst.technology)
        assertFalse(btFirst.isRandomized)
        assertEquals(-62, btFirst.minRssi)
        assertEquals(-60, btFirst.avgRssi)
        assertEquals(-58, btFirst.maxRssi)
        assertEquals(2, btFirst.sampleCount)

        val btSecond = analytics.btSummaries[1]
        assertEquals("5A:11:22:33:44:55", btSecond.address)
        assertTrue(btSecond.isRandomized)
        assertNull(btSecond.avgRssi)

        assertEquals(2, analytics.rangeEvents.size)
        assertEquals("Bluetooth", analytics.rangeEvents[0].radioType)
        assertEquals("Headset", analytics.rangeEvents[0].label)
        assertEquals("04:18:D6:11:22:33", analytics.rangeEvents[0].identifier)
        assertTrue(analytics.rangeEvents[0].enteredRange)
        assertFalse(analytics.rangeEvents[1].enteredRange)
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
