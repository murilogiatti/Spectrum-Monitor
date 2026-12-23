package com.example

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SignalCellularAlt
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.hardware.PermissionHelper
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppThemeMode
import com.example.ui.components.SpectrumSettingsDialog
import com.example.ui.screens.BluetoothScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.MobileScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.WifiScreen
import com.example.ui.screens.WifiSubTab
import com.example.ui.theme.SpectrumMonitorTheme
import com.example.ui.viewmodel.SpectrumViewModel
import java.util.Locale

enum class MainDestination(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
) {
    OVERVIEW(R.string.nav_overview, Icons.Filled.Dashboard, Icons.Outlined.Dashboard, "nav_overview"),
    WIFI(R.string.nav_wifi, Icons.Filled.Wifi, Icons.Outlined.Wifi, "nav_wifi"),
    MOBILE(R.string.nav_mobile, Icons.Filled.SignalCellularAlt, Icons.Outlined.SignalCellularAlt, "nav_mobile"),
    BLUETOOTH(R.string.nav_bluetooth, Icons.Filled.Bluetooth, Icons.Outlined.Bluetooth, "nav_bluetooth"),
    DIAGNOSTICS(R.string.nav_diagnostics, Icons.Filled.NetworkCheck, Icons.Outlined.NetworkCheck, "nav_diagnostics")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SpectrumMonitorRoot()
        }
    }
}

@Composable
fun SpectrumMonitorRoot(
    viewModel: SpectrumViewModel = viewModel()
) {
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val baseContext = LocalContext.current
    val activityResultRegistryOwner = LocalActivityResultRegistryOwner.current
    val onBackPressedDispatcherOwner = LocalOnBackPressedDispatcherOwner.current

    // Wrap baseContext in a ContextWrapper that overrides only resources so Activity/Registry owners remain intact
    val (localizedConfig, localizedContext) = remember(baseContext, preferences.language) {
        val locale = when (preferences.language) {
            AppLanguage.PT_BR -> Locale.forLanguageTag("pt-BR")
            AppLanguage.EN -> Locale.ENGLISH
        }
        val config = Configuration(baseContext.resources.configuration).apply {
            setLocale(locale)
        }
        val configResources = baseContext.createConfigurationContext(config).resources
        val wrapper = object : ContextWrapper(baseContext) {
            override fun getResources(): Resources = configResources
        }
        config to wrapper
    }

    val darkTheme = when (preferences.themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    val providedValues = buildList {
        add(LocalContext provides localizedContext)
        add(LocalConfiguration provides localizedConfig)
        activityResultRegistryOwner?.let { add(LocalActivityResultRegistryOwner provides it) }
        onBackPressedDispatcherOwner?.let { add(LocalOnBackPressedDispatcherOwner provides it) }
    }.toTypedArray()

    CompositionLocalProvider(*providedValues) {
        SpectrumMonitorTheme(darkTheme = darkTheme) {
            SpectrumMonitorApp(
                viewModel = viewModel,
                activityContext = baseContext
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpectrumMonitorApp(
    viewModel: SpectrumViewModel,
    activityContext: Context
) {
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val wifiState by viewModel.wifiState.collectAsStateWithLifecycle()
    val mobileState by viewModel.mobileState.collectAsStateWithLifecycle()
    val btState by viewModel.bluetoothState.collectAsStateWithLifecycle()
    val diagnostics by viewModel.connectionDiagnostics.collectAsStateWithLifecycle()
    val recommendations by viewModel.recommendationsByBand.collectAsStateWithLifecycle()
    val coexistence by viewModel.coexistenceSummary.collectAsStateWithLifecycle()
    val isProbingLatency by viewModel.isProbingLatency.collectAsStateWithLifecycle()
    val benchmarkLive by viewModel.benchmarkLiveResult.collectAsStateWithLifecycle()
    val peerServerRunning by viewModel.peerServerRunning.collectAsStateWithLifecycle()
    val savedBenchmarks by viewModel.savedBenchmarks.collectAsStateWithLifecycle()
    val calculatorState by viewModel.calculatorState.collectAsStateWithLifecycle()

    var currentDestination by remember { mutableStateOf(MainDestination.OVERVIEW) }
    var wifiSubTab by remember { mutableStateOf(WifiSubTab.NETWORKS) }
    var showSettings by remember { mutableStateOf(false) }

    val wifiPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.onPermissionsUpdated()
    }

    val mobilePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.onPermissionsUpdated()
    }

    val btPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.onPermissionsUpdated()
    }

    // Back handler returns to Overview from secondary tabs
    BackHandler(enabled = currentDestination != MainDestination.OVERVIEW) {
        currentDestination = MainDestination.OVERVIEW
    }

    fun openWifiSystemSettings() {
        runCatching {
            activityContext.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun openBluetoothSystemSettings() {
        runCatching {
            activityContext.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 600.dp

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    actions = {
                        IconButton(
                            onClick = { showSettings = true },
                            modifier = Modifier.testTag("top_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = stringResource(R.string.settings)
                            )
                        }
                    }
                )
            },
            bottomBar = {
                if (!isWideScreen) {
                    NavigationBar {
                        MainDestination.entries.forEach { dest ->
                            val selected = currentDestination == dest
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentDestination = dest },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(dest.labelRes),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp)
                                    )
                                },
                                modifier = Modifier.testTag(dest.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isWideScreen) {
                    NavigationRail {
                        MainDestination.entries.forEach { dest ->
                            val selected = currentDestination == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentDestination = dest },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(dest.labelRes),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag(dest.tag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (currentDestination) {
                        MainDestination.OVERVIEW -> OverviewScreen(
                            wifiState = wifiState,
                            mobileState = mobileState,
                            btState = btState,
                            diagnostics = diagnostics,
                            recommendations = recommendations,
                            coexistence = coexistence,
                            language = preferences.language,
                            isWideScreen = isWideScreen,
                            onRequestWifiPermissions = { wifiPermLauncher.launch(PermissionHelper.requiredWifiPermissions()) },
                            onRequestMobilePermissions = { mobilePermLauncher.launch(PermissionHelper.requiredMobilePermissions()) },
                            onRequestBtPermissions = { btPermLauncher.launch(PermissionHelper.requiredBluetoothPermissions()) },
                            onOpenWifiSettings = ::openWifiSystemSettings,
                            onOpenBtSettings = ::openBluetoothSystemSettings,
                            onScanWifi = viewModel::requestWifiScan,
                            onOpenMobile = { currentDestination = MainDestination.MOBILE },
                            onOpenCoexistence = {
                                wifiSubTab = WifiSubTab.COEXISTENCE_24
                                currentDestination = MainDestination.WIFI
                            },
                            onOpenWifiRecommendations = {
                                wifiSubTab = WifiSubTab.RECOMMENDATIONS
                                currentDestination = MainDestination.WIFI
                            }
                        )

                        MainDestination.WIFI -> WifiScreen(
                            wifiState = wifiState,
                            btState = btState,
                            recommendations = recommendations,
                            coexistence = coexistence,
                            regulatoryDomain = preferences.regulatoryDomain,
                            language = preferences.language,
                            activeSubTab = wifiSubTab,
                            onSubTabChange = { wifiSubTab = it },
                            onRequestWifiPermissions = { wifiPermLauncher.launch(PermissionHelper.requiredWifiPermissions()) },
                            onOpenWifiSettings = ::openWifiSystemSettings,
                            onScanWifi = viewModel::requestWifiScan
                        )

                        MainDestination.MOBILE -> MobileScreen(
                            mobileState = mobileState,
                            onRequestMobilePermissions = { mobilePermLauncher.launch(PermissionHelper.requiredMobilePermissions()) },
                            onRefreshMobile = viewModel::refreshMobileNetwork
                        )

                        MainDestination.BLUETOOTH -> BluetoothScreen(
                            btState = btState,
                            onRequestBtPermissions = { btPermLauncher.launch(PermissionHelper.requiredBluetoothPermissions()) },
                            onOpenBtSettings = ::openBluetoothSystemSettings,
                            onToggleBleScan = viewModel::toggleBleScan,
                            onToggleClassicDiscovery = viewModel::toggleClassicDiscovery
                        )

                        MainDestination.DIAGNOSTICS -> DiagnosticsScreen(
                            diagnostics = diagnostics,
                            isProbingLatency = isProbingLatency,
                            benchmarkLive = benchmarkLive,
                            peerServerRunning = peerServerRunning,
                            savedBenchmarks = savedBenchmarks,
                            calculatorState = calculatorState,
                            language = preferences.language,
                            onProbeLatency = viewModel::probeGatewayLatency,
                            onRunBenchmark = viewModel::runLanBenchmark,
                            onCancelBenchmark = viewModel::cancelLanBenchmark,
                            onTogglePeerServer = viewModel::togglePeerServer,
                            onDeleteBenchmark = viewModel::deleteBenchmark,
                            onUpdateCalculator = viewModel::updateCalculator
                        )
                    }
                }
            }
        }
    }

    if (showSettings) {
        SpectrumSettingsDialog(
            preferences = preferences,
            onLanguageChange = viewModel::setLanguage,
            onThemeChange = viewModel::setThemeMode,
            onDomainChange = viewModel::setRegulatoryDomain,
            onDismiss = { showSettings = false }
        )
    }
}
