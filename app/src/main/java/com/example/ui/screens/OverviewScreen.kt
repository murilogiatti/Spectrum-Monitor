package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SignalCellularAlt
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.hardware.BluetoothScannerState
import com.example.data.hardware.WifiScannerState
import com.example.domain.model.AppLanguage
import com.example.domain.model.ChannelRecommendation
import com.example.domain.model.CoexistenceSummary
import com.example.domain.model.ConnectionDiagnostics
import com.example.domain.model.MobileNetworkState
import com.example.domain.model.WifiBand
import com.example.ui.components.FitButton
import com.example.ui.components.FitOutlinedButton
import com.example.ui.components.GradeBadge
import com.example.ui.components.HardwareStatusBanner
import com.example.ui.components.KeyValueRow
import com.example.ui.components.MetricCard
import com.example.ui.components.PermissionPromptCard
import com.example.ui.components.SignalPill
import com.example.ui.components.SmallTagBadge
import com.example.ui.components.WifiBandDistributionChart
import com.example.ui.components.cellularRsrpColor
import com.example.ui.components.signalColorForDbm
import com.example.ui.theme.SpectrumColors

@Composable
fun OverviewScreen(
    wifiState: WifiScannerState,
    mobileState: MobileNetworkState,
    btState: BluetoothScannerState,
    diagnostics: ConnectionDiagnostics,
    recommendations: Map<WifiBand, List<ChannelRecommendation>>,
    coexistence: CoexistenceSummary,
    language: AppLanguage,
    isWideScreen: Boolean,
    onRequestWifiPermissions: () -> Unit,
    onRequestMobilePermissions: () -> Unit,
    onRequestBtPermissions: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onOpenBtSettings: () -> Unit,
    onScanWifi: () -> Unit,
    onOpenMobile: () -> Unit,
    onOpenCoexistence: () -> Unit,
    onOpenWifiRecommendations: () -> Unit,
    modifier: Modifier = Modifier
) {
    val na = stringResource(R.string.not_available_device)
    val best24 = recommendations[WifiBand.BAND_2_4_GHZ]?.firstOrNull()
    val best5 = recommendations[WifiBand.BAND_5_GHZ]?.firstOrNull()
    val best6 = recommendations[WifiBand.BAND_6_GHZ]?.firstOrNull()
    val primarySim = mobileState.activeSims.firstOrNull { it.isDefaultData } ?: mobileState.activeSims.firstOrNull()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("overview_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.overview_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SmallTagBadge(
                        text = stringResource(R.string.offline_local_badge),
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                FitButton(
                    text = if (wifiState.isScanning) stringResource(R.string.scanning) else stringResource(R.string.scan_now),
                    icon = Icons.Outlined.Refresh,
                    onClick = onScanWifi,
                    enabled = wifiState.hasPermission && wifiState.hardware.isWifiEnabled,
                    modifier = Modifier.testTag("overview_scan_button")
                )
            }
        }

        // Permission & hardware warnings (shown strictly when needed)
        if (!wifiState.hasPermission) {
            item {
                PermissionPromptCard(
                    title = stringResource(R.string.perm_wifi_title),
                    rationale = stringResource(R.string.perm_wifi_rationale),
                    buttonLabel = stringResource(R.string.grant_permissions),
                    onGrantClick = onRequestWifiPermissions,
                    testTag = "overview_grant_wifi_perm"
                )
            }
        } else if (!wifiState.hardware.hasWifiHardware) {
            item {
                HardwareStatusBanner(
                    title = stringResource(R.string.nav_wifi),
                    description = stringResource(R.string.wifi_unavailable_desc),
                    actionLabel = null,
                    onActionClick = null
                )
            }
        } else if (!wifiState.hardware.isWifiEnabled) {
            item {
                HardwareStatusBanner(
                    title = stringResource(R.string.wifi_disabled_title),
                    description = stringResource(R.string.wifi_disabled_desc),
                    actionLabel = stringResource(R.string.open_settings),
                    onActionClick = onOpenWifiSettings
                )
            }
        }

        if (mobileState.hasTelephonyHardware && !mobileState.hasPhoneStatePermission) {
            item {
                PermissionPromptCard(
                    title = stringResource(R.string.perm_mobile_title),
                    rationale = stringResource(R.string.perm_mobile_rationale),
                    buttonLabel = stringResource(R.string.grant_permissions),
                    onGrantClick = onRequestMobilePermissions,
                    testTag = "overview_grant_mobile_perm"
                )
            }
        }

        if (!btState.hasScanPermission) {
            item {
                PermissionPromptCard(
                    title = stringResource(R.string.perm_bt_title),
                    rationale = stringResource(R.string.perm_bt_rationale),
                    buttonLabel = stringResource(R.string.grant_permissions),
                    onGrantClick = onRequestBtPermissions,
                    testTag = "overview_grant_bt_perm"
                )
            }
        } else if (!btState.hasBluetoothHardware) {
            item {
                HardwareStatusBanner(
                    title = stringResource(R.string.nav_bluetooth),
                    description = stringResource(R.string.bt_unavailable_desc),
                    actionLabel = null,
                    onActionClick = null
                )
            }
        } else if (!btState.isBluetoothEnabled) {
            item {
                HardwareStatusBanner(
                    title = stringResource(R.string.bt_disabled_title),
                    description = stringResource(R.string.bt_disabled_desc),
                    actionLabel = stringResource(R.string.open_settings),
                    onActionClick = onOpenBtSettings
                )
            }
        }

        // Responsive KPI Grid
        item {
            val wifi24Count = wifiState.networks.count { it.band == WifiBand.BAND_2_4_GHZ }
            val wifi5Count = wifiState.networks.count { it.band == WifiBand.BAND_5_GHZ }
            val wifi6Count = wifiState.networks.count { it.band == WifiBand.BAND_6_GHZ }
            val wifiSub = "2,4G: $wifi24Count • 5G: $wifi5Count • 6G: $wifi6Count"

            val mobileVal = primarySim?.generation?.label ?: "${mobileState.activeSims.size} SIM"
            val mobileSub = if (mobileState.activeSims.isEmpty()) {
                stringResource(R.string.mobile_no_sim_title)
            } else {
                mobileState.activeSims.joinToString(" • ") { s ->
                    val kind = if (s.isEmbeddedEsim) "eSIM" else "SIM${s.slotIndex + 1}"
                    "$kind ${s.carrierName}"
                }
            }

            val btSub = "Classic: ${coexistence.btClassicCount} • BLE: ${coexistence.bleCount}"
            val connVal = if (diagnostics.isConnectedWifi) {
                diagnostics.rssiDbm?.let { "$it dBm" } ?: stringResource(R.string.connected)
            } else {
                "—"
            }
            val connSub = if (diagnostics.isConnectedWifi) {
                val ssidTxt = diagnostics.ssid ?: na
                val phyTxt = diagnostics.txLinkSpeedMbps?.let { " • PHY $it Mbps" }.orEmpty()
                "$ssidTxt$phyTxt"
            } else {
                stringResource(R.string.overview_no_wifi_conn)
            }

            if (isWideScreen) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MetricCard(
                        title = stringResource(R.string.overview_wifi_nearby),
                        value = wifiState.networks.size.toString(),
                        subtitle = wifiSub,
                        icon = Icons.Outlined.Wifi,
                        accent = SpectrumColors.Band24,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        title = stringResource(R.string.overview_mobile_active),
                        value = mobileVal,
                        subtitle = mobileSub,
                        icon = Icons.Outlined.SignalCellularAlt,
                        accent = cellularRsrpColor(primarySim?.rsrpDbm),
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        title = stringResource(R.string.overview_bt_nearby),
                        value = btState.devices.size.toString(),
                        subtitle = btSub,
                        icon = Icons.Outlined.Bluetooth,
                        accent = SpectrumColors.BluetoothBle,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        title = stringResource(R.string.overview_current_conn),
                        value = connVal,
                        subtitle = connSub,
                        icon = Icons.Outlined.Speed,
                        accent = signalColorForDbm(diagnostics.rssiDbm),
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricCard(
                            title = stringResource(R.string.overview_wifi_nearby),
                            value = wifiState.networks.size.toString(),
                            subtitle = wifiSub,
                            icon = Icons.Outlined.Wifi,
                            accent = SpectrumColors.Band24,
                            modifier = Modifier.weight(1f)
                        )
                        MetricCard(
                            title = stringResource(R.string.overview_mobile_active),
                            value = mobileVal,
                            subtitle = mobileSub,
                            icon = Icons.Outlined.SignalCellularAlt,
                            accent = cellularRsrpColor(primarySim?.rsrpDbm),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricCard(
                            title = stringResource(R.string.overview_bt_nearby),
                            value = btState.devices.size.toString(),
                            subtitle = btSub,
                            icon = Icons.Outlined.Bluetooth,
                            accent = SpectrumColors.BluetoothBle,
                            modifier = Modifier.weight(1f)
                        )
                        MetricCard(
                            title = stringResource(R.string.overview_current_conn),
                            value = connVal,
                            subtitle = connSub,
                            icon = Icons.Outlined.Speed,
                            accent = signalColorForDbm(diagnostics.rssiDbm),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Visual Band & Signal Distribution Chart
        item {
            WifiBandDistributionChart(networks = wifiState.networks)
        }

        // Active Mobile SIM / eSIM Snapshot Card
        if (mobileState.hasTelephonyHardware) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.mobile_title),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            FitOutlinedButton(
                                text = stringResource(R.string.nav_mobile),
                                trailingIcon = Icons.AutoMirrored.Outlined.ArrowForward,
                                onClick = onOpenMobile,
                                modifier = Modifier.testTag("overview_open_mobile_btn")
                            )
                        }
                        if (mobileState.activeSims.isEmpty()) {
                            Text(
                                text = stringResource(R.string.mobile_no_sim_title),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            mobileState.activeSims.forEach { sim ->
                                val kind = if (sim.isEmbeddedEsim) {
                                    stringResource(R.string.mobile_esim_badge)
                                } else {
                                    stringResource(R.string.mobile_physical_sim_badge)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Slot ${sim.slotIndex + 1} • ${sim.carrierName} ($kind)",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "${sim.generation.label} • ${sim.servingCell?.bandLabel ?: sim.dataNetworkTypeName}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    SignalPill(rssiDbm = sim.rsrpDbm, isCellularRsrp = true)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Current Wi-Fi connection summary card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.overview_current_conn),
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (diagnostics.isConnectedWifi) {
                            SignalPill(rssiDbm = diagnostics.rssiDbm)
                        }
                    }
                    if (!diagnostics.isConnectedWifi) {
                        Text(
                            text = stringResource(R.string.overview_no_wifi_conn),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        KeyValueRow(stringResource(R.string.label_ssid), diagnostics.ssid ?: na)
                        KeyValueRow(
                            stringResource(R.string.label_frequency),
                            diagnostics.frequencyMhz?.let { "$it MHz (${diagnostics.band.label}, Ch ${diagnostics.primaryChannel ?: "-"})" } ?: na,
                            monoValue = true
                        )
                        KeyValueRow(
                            stringResource(R.string.diag_tx_phy) + " / " + stringResource(R.string.diag_rx_phy),
                            "${diagnostics.txLinkSpeedMbps?.let { "$it Mbps" } ?: "N/D"} / ${diagnostics.rxLinkSpeedMbps?.let { "$it Mbps" } ?: "N/D"}",
                            monoValue = true
                        )
                        KeyValueRow(
                            stringResource(R.string.diag_local_ip),
                            diagnostics.localIpAddresses.firstOrNull() ?: na,
                            monoValue = true
                        )
                    }
                }
            }
        }

        // Channel Recommendations Snapshot
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.overview_best_channels),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        FitOutlinedButton(
                            text = stringResource(R.string.overview_view_channels),
                            icon = Icons.Outlined.Radar,
                            onClick = onOpenWifiRecommendations
                        )
                    }
                    listOfNotNull(best24, best5, best6).forEach { rec ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${rec.band.label} • Ch ${rec.channel} (${rec.recommendedWidthMhz} MHz)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (language == AppLanguage.PT_BR) rec.reasonPt else rec.reasonEn,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            }
                            GradeBadge(grade = rec.grade, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        }

        // 2.4 GHz Coexistence quick action card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.coex_title),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        GradeBadge(grade = coexistence.riskLevel)
                    }
                    Text(
                        text = if (language == AppLanguage.PT_BR) {
                            coexistence.findingsPt.firstOrNull().orEmpty()
                        } else {
                            coexistence.findingsEn.firstOrNull().orEmpty()
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FitOutlinedButton(
                        text = stringResource(R.string.overview_coexistence_cta),
                        trailingIcon = Icons.AutoMirrored.Outlined.ArrowForward,
                        onClick = onOpenCoexistence,
                        modifier = Modifier.testTag("overview_coexistence_button")
                    )
                }
            }
        }

        // Hardware capabilities
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(stringResource(R.string.overview_hw_caps), style = MaterialTheme.typography.titleMedium)
                    }
                    fun boolStr(v: Boolean?): String = when (v) {
                        true -> if (language == AppLanguage.PT_BR) "Suportado" else "Supported"
                        false -> if (language == AppLanguage.PT_BR) "Não suportado" else "Unsupported"
                        null -> na
                    }
                    KeyValueRow("Wi-Fi 5 GHz", boolStr(wifiState.hardware.supports5GHz))
                    KeyValueRow("Wi-Fi 6 GHz (6E)", boolStr(wifiState.hardware.supports6GHz))
                    KeyValueRow("Wi-Fi 6 (802.11ax)", boolStr(wifiState.hardware.supportsWifi6))
                    KeyValueRow("Wi-Fi 7 (802.11be)", boolStr(wifiState.hardware.supportsWifi7))
                    KeyValueRow("Bluetooth LE (BLE)", boolStr(btState.hasBleHardware))
                    KeyValueRow("Telefonia (SIM / eSIM)", boolStr(mobileState.hasTelephonyHardware))
                }
            }
        }
    }
}
