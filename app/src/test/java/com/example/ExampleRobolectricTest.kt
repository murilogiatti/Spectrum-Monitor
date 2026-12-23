package com.example

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.BenchmarkResultEntity
import com.example.data.db.SpectrumDatabase
import com.example.data.hardware.BluetoothMonitorManager
import com.example.data.hardware.BluetoothScannerState
import com.example.data.hardware.MobileNetworkManager
import com.example.data.hardware.PermissionHelper
import com.example.data.hardware.WifiScannerManager
import com.example.data.hardware.WifiScannerState
import com.example.data.repository.SpectrumRepository
import com.example.domain.engine.CoexistenceAnalyzer
import com.example.domain.model.AppLanguage
import com.example.domain.model.ConnectionDiagnostics
import com.example.domain.model.MobileNetworkState
import com.example.domain.model.WifiBand
import com.example.domain.model.WifiHardwareCapabilities
import com.example.domain.model.WifiStandard
import com.example.ui.screens.MobileScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.theme.SpectrumMonitorTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `app name and localization resources load for PT-BR and EN`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Spectrum Monitor", context.getString(R.string.app_name))

        val ptConfig = Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("pt-BR"))
        }
        val ptCtx = context.createConfigurationContext(ptConfig)
        assertEquals("Geral", ptCtx.getString(R.string.nav_overview))
        assertEquals("Móvel", ptCtx.getString(R.string.nav_mobile))
        assertEquals("Não disponível neste dispositivo", ptCtx.getString(R.string.not_available_device))

        val enConfig = Configuration(context.resources.configuration).apply {
            setLocale(Locale.ENGLISH)
        }
        val enCtx = context.createConfigurationContext(enConfig)
        assertEquals("Home", enCtx.getString(R.string.nav_overview))
        assertEquals("Mobile", enCtx.getString(R.string.nav_mobile))
        assertEquals("Not available on this device", enCtx.getString(R.string.not_available_device))
    }

    @Test
    fun `denied permissions and disabled radios are handled gracefully without crashes`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertFalse(PermissionHelper.hasWifiScanPermission(context))
        assertFalse(PermissionHelper.hasBluetoothScanPermission(context))
        assertFalse(PermissionHelper.hasPhoneStatePermission(context))

        val wifiManager = WifiScannerManager(context)
        wifiManager.register()
        assertFalse(wifiManager.state.value.hasPermission)
        assertFalse(wifiManager.requestScan())
        wifiManager.unregister()

        val mobileManager = MobileNetworkManager(context)
        mobileManager.refresh()
        assertFalse(mobileManager.state.value.hasPhoneStatePermission)

        val btManager = BluetoothMonitorManager(context)
        btManager.register()
        assertFalse(btManager.state.value.hasScanPermission)
        assertFalse(btManager.startBleScan())
        assertFalse(btManager.startClassicDiscovery())
        btManager.unregister()
    }

    @Test
    fun `room database persists and deletes LAN benchmark results`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, SpectrumDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = SpectrumRepository(db.spectrumDao())
            val id = repo.saveBenchmark(
                BenchmarkResultEntity(
                    timestampMs = 1_700_000_000_000L,
                    targetHost = "192.168.1.10",
                    targetPort = 5201,
                    protocol = "iperf3 TCP",
                    direction = "BIDIRECTIONAL",
                    durationSec = 6,
                    ssid = "Lab5G",
                    band = "5 GHz",
                    primaryChannel = 36,
                    channelWidthMhz = 80,
                    phyRateMbps = 866,
                    uploadMbps = 410.5,
                    downloadMbps = 452.2,
                    latencyMs = 2.1,
                    jitterMs = 0.4,
                    packetLossPercent = 0.0
                )
            )
            val saved = repo.allBenchmarks.first()
            assertEquals(1, saved.size)
            assertEquals("192.168.1.10", saved.first().targetHost)
            assertEquals(80, saved.first().channelWidthMhz)

            repo.deleteBenchmark(id)
            assertTrue(repo.allBenchmarks.first().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun `overview and mobile screens render cleanly in dark theme with denied permissions`() {
        val emptyDiag = ConnectionDiagnostics(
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
        composeTestRule.setContent {
            SpectrumMonitorTheme(darkTheme = true) {
                OverviewScreen(
                    wifiState = WifiScannerState(
                        hardware = WifiHardwareCapabilities(hasWifiHardware = true, isWifiEnabled = false),
                        hasPermission = false
                    ),
                    mobileState = MobileNetworkState(
                        hasTelephonyHardware = true,
                        hasPhoneStatePermission = false,
                        hasLocationPermission = false
                    ),
                    btState = BluetoothScannerState(
                        hasBluetoothHardware = true,
                        isBluetoothEnabled = false,
                        hasScanPermission = false
                    ),
                    diagnostics = emptyDiag,
                    recommendations = emptyMap(),
                    coexistence = CoexistenceAnalyzer.analyze(emptyList(), emptyList()),
                    language = AppLanguage.PT_BR,
                    isWideScreen = true,
                    onRequestWifiPermissions = {},
                    onRequestMobilePermissions = {},
                    onRequestBtPermissions = {},
                    onOpenWifiSettings = {},
                    onOpenBtSettings = {},
                    onScanWifi = {},
                    onOpenMobile = {},
                    onOpenCoexistence = {},
                    onOpenWifiRecommendations = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("overview_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("overview_grant_wifi_perm").assertIsDisplayed()
    }

    @Test
    fun `mobile screen renders cleanly with denied permissions`() {
        composeTestRule.setContent {
            SpectrumMonitorTheme(darkTheme = false) {
                MobileScreen(
                    mobileState = MobileNetworkState(
                        hasTelephonyHardware = true,
                        hasPhoneStatePermission = false,
                        hasLocationPermission = false
                    ),
                    onRequestMobilePermissions = {},
                    onRefreshMobile = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("mobile_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("mobile_grant_perm_btn").assertIsDisplayed()
    }

    @Test
    fun `main activity launches and composes root without activity result registry crash`() {
        val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertTrue(activity != null && !activity.isFinishing)
        controller.pause().stop().destroy()
    }
}
