package com.example

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.SpectrumDatabase
import com.example.data.export.ReportExporter
import com.example.data.hardware.BluetoothMonitorManager
import com.example.data.hardware.BluetoothScannerState
import com.example.data.hardware.PermissionHelper
import com.example.data.hardware.WifiScannerManager
import com.example.data.hardware.WifiScannerState
import com.example.data.repository.SpectrumRepository
import com.example.domain.engine.CoexistenceAnalyzer
import com.example.domain.model.AppLanguage
import com.example.domain.model.ConnectionDiagnostics
import com.example.domain.model.WifiBand
import com.example.domain.model.WifiHardwareCapabilities
import com.example.domain.model.WifiStandard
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
        assertEquals("Visão geral", ptCtx.getString(R.string.nav_overview))
        assertEquals("Não disponível neste dispositivo", ptCtx.getString(R.string.not_available_device))

        val enConfig = Configuration(context.resources.configuration).apply {
            setLocale(Locale.ENGLISH)
        }
        val enCtx = context.createConfigurationContext(enConfig)
        assertEquals("Overview", enCtx.getString(R.string.nav_overview))
        assertEquals("Not available on this device", enCtx.getString(R.string.not_available_device))
    }

    @Test
    fun `denied permissions and disabled radios are handled gracefully without crashes`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertFalse(PermissionHelper.hasWifiScanPermission(context))
        assertFalse(PermissionHelper.hasBluetoothScanPermission(context))

        val wifiManager = WifiScannerManager(context)
        wifiManager.register()
        assertFalse(wifiManager.state.value.hasPermission)
        assertFalse(wifiManager.requestScan())
        wifiManager.unregister()

        val btManager = BluetoothMonitorManager(context)
        btManager.register()
        assertFalse(btManager.state.value.hasScanPermission)
        assertFalse(btManager.startBleScan())
        assertFalse(btManager.startClassicDiscovery())
        btManager.unregister()
    }

    @Test
    fun `room database persists monitoring sessions and supports erase all`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, SpectrumDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = SpectrumRepository(db.spectrumDao())
            val sessionId = repo.startSession("Escritório", "5G Test", 10, false)
            repo.finishSession(sessionId)

            val saved = repo.allSessions.first()
            assertEquals(1, saved.size)
            assertEquals("Escritório", saved.first().name)
            assertFalse(saved.first().isActive)

            val analytics = repo.getSessionAnalytics(saved.first())
            val json = ReportExporter.buildJson(analytics, anonymizeMac = true)
            assertTrue(json.contains("\"macAnonymized\": true"))

            repo.eraseAllLocalData()
            assertTrue(repo.allSessions.first().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun `overview screen renders cleanly in dark theme tablet mode with denied permissions`() {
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
                    onRequestBtPermissions = {},
                    onOpenWifiSettings = {},
                    onOpenBtSettings = {},
                    onScanWifi = {},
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
    fun `main activity launches and composes root without activity result registry crash`() {
        val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertTrue(activity != null && !activity.isFinishing)
        controller.pause().stop().destroy()
    }
}
