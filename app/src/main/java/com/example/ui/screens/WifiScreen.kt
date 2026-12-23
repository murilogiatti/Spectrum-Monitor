package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.hardware.BluetoothScannerState
import com.example.data.hardware.WifiScannerManager
import com.example.data.hardware.WifiScannerState
import com.example.domain.model.AppLanguage
import com.example.domain.model.ChannelRecommendation
import com.example.domain.model.CoexistenceSummary
import com.example.domain.model.RegulatoryDomain
import com.example.domain.model.SsidGroup
import com.example.domain.model.WifiBand
import com.example.domain.model.WifiNetwork
import com.example.domain.model.WifiSortOption
import com.example.ui.components.ChannelSpectrumCanvas
import com.example.ui.components.DisclaimerBanner
import com.example.ui.components.GradeBadge
import com.example.ui.components.HardwareStatusBanner
import com.example.ui.components.KeyValueRow
import com.example.ui.components.MiniRssiSparkline
import com.example.ui.components.PermissionPromptCard
import com.example.ui.components.SignalPill
import com.example.ui.components.SmallTagBadge
import com.example.ui.components.TemporalSignalStabilityChart
import com.example.ui.components.signalColorForDbm
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SpectrumColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class WifiSubTab {
    NETWORKS,
    CHANNELS,
    RECOMMENDATIONS,
    COEXISTENCE_24
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WifiScreen(
    wifiState: WifiScannerState,
    btState: BluetoothScannerState,
    recommendations: Map<WifiBand, List<ChannelRecommendation>>,
    coexistence: CoexistenceSummary,
    regulatoryDomain: RegulatoryDomain,
    language: AppLanguage,
    activeSubTab: WifiSubTab,
    onSubTabChange: (WifiSubTab) -> Unit,
    onRequestWifiPermissions: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onScanWifi: () -> Unit,
    modifier: Modifier = Modifier
) {
    var inspectedNetwork by remember { mutableStateOf<WifiNetwork?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("wifi_screen")
    ) {
        // Sub-navigation Segmented Buttons
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            val tabs = listOf(
                WifiSubTab.NETWORKS to stringResource(R.string.wifi_tab_networks),
                WifiSubTab.CHANNELS to stringResource(R.string.wifi_tab_channels),
                WifiSubTab.RECOMMENDATIONS to stringResource(R.string.wifi_tab_recommendations),
                WifiSubTab.COEXISTENCE_24 to stringResource(R.string.wifi_tab_coexistence)
            )
            tabs.forEachIndexed { index, (tab, label) ->
                SegmentedButton(
                    selected = activeSubTab == tab,
                    onClick = { onSubTabChange(tab) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = tabs.size),
                    modifier = Modifier.testTag("wifi_subtab_${tab.name.lowercase()}")
                ) {
                    Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        when (activeSubTab) {
            WifiSubTab.NETWORKS -> WifiNetworksSubScreen(
                wifiState = wifiState,
                onRequestWifiPermissions = onRequestWifiPermissions,
                onOpenWifiSettings = onOpenWifiSettings,
                onScanWifi = onScanWifi,
                onSelectNetwork = { inspectedNetwork = it }
            )
            WifiSubTab.CHANNELS -> WifiChannelGraphSubScreen(
                wifiState = wifiState,
                onSelectNetwork = { inspectedNetwork = it }
            )
            WifiSubTab.RECOMMENDATIONS -> WifiRecommendationsSubScreen(
                wifiState = wifiState,
                recommendations = recommendations,
                regulatoryDomain = regulatoryDomain,
                language = language
            )
            WifiSubTab.COEXISTENCE_24 -> WifiCoexistence24SubScreen(
                wifiState = wifiState,
                btState = btState,
                coexistence = coexistence,
                language = language
            )
        }
    }

    inspectedNetwork?.let { ap ->
        ModalBottomSheet(onDismissRequest = { inspectedNetwork = null }) {
            WifiNetworkDetailSheet(network = ap)
        }
    }
}

@Composable
private fun WifiNetworksSubScreen(
    wifiState: WifiScannerState,
    onRequestWifiPermissions: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onScanWifi: () -> Unit,
    onSelectNetwork: (WifiNetwork) -> Unit
) {
    var sortOption by remember { mutableStateOf(WifiSortOption.SIGNAL_DESC) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var groupBySsid by remember { mutableStateOf(true) }
    var selectedBand by remember { mutableStateOf<WifiBand?>(null) }
    var expandedGroups by remember { mutableStateOf<Set<String>>(emptySet()) }

    val hiddenLabel = stringResource(R.string.hidden_ssid)
    val filtered = remember(wifiState.networks, selectedBand, sortOption) {
        val bandFiltered = if (selectedBand == null) wifiState.networks else wifiState.networks.filter { it.band == selectedBand }
        WifiScannerManager.sortNetworks(bandFiltered, sortOption)
    }
    val groups = remember(filtered, hiddenLabel) {
        WifiScannerManager.groupBySsid(filtered, hiddenLabel)
    }

    val ageSec = if (wifiState.lastUpdatedMs > 0L) {
        ((System.currentTimeMillis() - wifiState.lastUpdatedMs) / 1000L).coerceAtLeast(0L)
    } else -1L

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!wifiState.hasPermission) {
            item {
                PermissionPromptCard(
                    title = stringResource(R.string.perm_wifi_title),
                    rationale = stringResource(R.string.perm_wifi_rationale),
                    buttonLabel = stringResource(R.string.grant_permissions),
                    onGrantClick = onRequestWifiPermissions,
                    testTag = "wifi_grant_perm_btn"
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

        // Scan bar & Android throttling status
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (wifiState.isThrottled) {
                                    stringResource(R.string.throttle_limited, wifiState.nextScanCooldownSec)
                                } else {
                                    stringResource(R.string.throttle_status, wifiState.remainingScansInWindow)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (wifiState.isThrottled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                            if (ageSec >= 0) {
                                Text(
                                    text = if (ageSec > 90) {
                                        stringResource(R.string.data_age_stale, ageSec.toInt())
                                    } else {
                                        stringResource(R.string.data_age_fresh, ageSec.toInt())
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Button(
                            onClick = onScanWifi,
                            enabled = wifiState.hasPermission && wifiState.hardware.isWifiEnabled,
                            modifier = Modifier.testTag("wifi_scan_button")
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(
                                text = if (wifiState.isScanning) stringResource(R.string.scanning) else stringResource(R.string.scan_now),
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }
                    }

                    // Band chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedBand == null,
                            onClick = { selectedBand = null },
                            label = { Text("${stringResource(R.string.all)} (${wifiState.networks.size})") }
                        )
                        listOf(WifiBand.BAND_2_4_GHZ, WifiBand.BAND_5_GHZ, WifiBand.BAND_6_GHZ).forEach { band ->
                            val count = wifiState.networks.count { it.band == band }
                            FilterChip(
                                selected = selectedBand == band,
                                onClick = { selectedBand = band },
                                label = { Text("${band.label} ($count)") }
                            )
                        }
                    }

                    // Sort + Group by SSID controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            OutlinedButton(
                                onClick = { sortMenuExpanded = true },
                                modifier = Modifier.testTag("wifi_sort_button")
                            ) {
                                Icon(Icons.Outlined.Sort, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "${stringResource(R.string.sort_by)}: ${sortLabel(sortOption)}",
                                    modifier = Modifier.padding(start = 6.dp),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                            DropdownMenu(expanded = sortMenuExpanded, onDismissRequest = { sortMenuExpanded = false }) {
                                WifiSortOption.entries.forEach { opt ->
                                    DropdownMenuItem(
                                        text = { Text(sortLabel(opt)) },
                                        onClick = {
                                            sortOption = opt
                                            sortMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(R.string.group_by_ssid), style = MaterialTheme.typography.labelMedium)
                            Switch(
                                checked = groupBySsid,
                                onCheckedChange = { groupBySsid = it },
                                modifier = Modifier.testTag("wifi_group_ssid_switch")
                            )
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Wifi,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(stringResource(R.string.wifi_empty_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.wifi_empty_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else if (groupBySsid) {
            items(groups, key = { it.ssidKey }) { group ->
                if (group.accessPoints.size == 1) {
                    WifiApCard(ap = group.accessPoints.first(), onClick = { onSelectNetwork(group.accessPoints.first()) })
                } else {
                    val isExpanded = group.ssidKey in expandedGroups
                    SsidGroupCard(
                        group = group,
                        expanded = isExpanded,
                        onToggleExpand = {
                            expandedGroups = if (isExpanded) expandedGroups - group.ssidKey else expandedGroups + group.ssidKey
                        },
                        onSelectAp = onSelectNetwork
                    )
                }
            }
        } else {
            items(filtered, key = { it.bssid }) { ap ->
                WifiApCard(ap = ap, onClick = { onSelectNetwork(ap) })
            }
        }
    }
}

@Composable
private fun sortLabel(option: WifiSortOption): String = when (option) {
    WifiSortOption.SIGNAL_DESC -> stringResource(R.string.sort_rssi)
    WifiSortOption.FREQUENCY_ASC -> stringResource(R.string.sort_freq)
    WifiSortOption.CHANNEL_ASC -> stringResource(R.string.sort_channel)
    WifiSortOption.NAME_ASC -> stringResource(R.string.sort_name)
    WifiSortOption.LAST_SEEN_DESC -> stringResource(R.string.sort_last_seen)
}

@Composable
private fun SsidGroupCard(
    group: SsidGroup,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onSelectAp: (WifiNetwork) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (group.hasConnectedAp) 1.5.dp else 1.dp,
            color = if (group.hasConnectedAp) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = group.displaySsid,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (group.hasConnectedAp) {
                            SmallTagBadge(stringResource(R.string.connected))
                        }
                    }
                    Text(
                        text = stringResource(R.string.ap_count_format, group.accessPoints.size) +
                            " • " + group.accessPoints.map { it.band.label }.distinct().joinToString(" / "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SignalPill(rssiDbm = group.strongestRssiDbm)
                    Icon(
                        imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = null
                    )
                }
            }

            if (expanded) {
                HorizontalDivider()
                group.accessPoints.forEach { ap ->
                    WifiApCompactRow(ap = ap, onClick = { onSelectAp(ap) })
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }
        }
    }
}

@Composable
private fun WifiApCompactRow(
    ap: WifiNetwork,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = ap.bssid + (ap.manufacturer?.let { " • $it" }.orEmpty()),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "${ap.band.label} • Ch ${ap.primaryChannel} • ${ap.frequencyMhz} MHz • ${ap.channelWidthMhz?.let { "$it MHz" } ?: "N/D"} • ${ap.standard.label}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        SignalPill(rssiDbm = ap.rssiDbm)
    }
}

@Composable
private fun WifiApCard(
    ap: WifiNetwork,
    onClick: () -> Unit
) {
    val ssidDisplay = if (ap.isHidden) stringResource(R.string.hidden_ssid) else ap.ssid
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (ap.isConnected) 1.5.dp else 1.dp,
            color = if (ap.isConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = ssidDisplay,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (ap.isConnected) {
                            SmallTagBadge(stringResource(R.string.connected))
                        }
                        if (ap.isDfs) {
                            SmallTagBadge(stringResource(R.string.dfs_channel_badge), tint = SpectrumColors.DfsZone)
                        }
                    }
                    Text(
                        text = ap.bssid + (ap.manufacturer?.let { " • $it" } ?: ""),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                SignalPill(rssiDbm = ap.rssiDbm)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SmallTagBadge(
                    text = "${ap.band.label} • Ch ${ap.primaryChannel}",
                    tint = when (ap.band) {
                        WifiBand.BAND_2_4_GHZ -> SpectrumColors.Band24
                        WifiBand.BAND_5_GHZ -> SpectrumColors.Band5
                        WifiBand.BAND_6_GHZ -> SpectrumColors.Band6
                        WifiBand.UNKNOWN -> MaterialTheme.colorScheme.primary
                    }
                )
                ap.channelWidthMhz?.let { SmallTagBadge("${it} MHz", tint = MaterialTheme.colorScheme.secondary) }
                SmallTagBadge("${ap.qualityPercent}%", tint = signalColorForDbm(ap.rssiDbm))
                if (ap.isRandomizedMac) {
                    SmallTagBadge(stringResource(R.string.mac_randomized_badge), tint = MaterialTheme.colorScheme.tertiary)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = "${ap.security} • ${ap.standard.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "${ap.frequencyMhz} MHz",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun WifiNetworkDetailSheet(network: WifiNetwork) {
    val na = stringResource(R.string.not_available_device)
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (network.isHidden) stringResource(R.string.hidden_ssid) else network.ssid,
                style = MaterialTheme.typography.titleLarge
            )
            SignalPill(rssiDbm = network.rssiDbm)
        }

        HorizontalDivider()
        KeyValueRow(stringResource(R.string.label_bssid), network.bssid, monoValue = true)
        KeyValueRow(
            stringResource(R.string.label_manufacturer),
            network.manufacturer ?: if (network.isRandomizedMac) stringResource(R.string.mac_randomized_badge) else stringResource(R.string.unknown)
        )
        KeyValueRow(stringResource(R.string.label_band), network.band.label)
        KeyValueRow(stringResource(R.string.label_frequency), "${network.frequencyMhz} MHz (${network.spanStartMhz}–${network.spanEndMhz} MHz)", monoValue = true)
        KeyValueRow(stringResource(R.string.label_primary_channel), "Ch ${network.primaryChannel}" + if (network.isDfs) " (DFS)" else "", monoValue = true)
        KeyValueRow(stringResource(R.string.label_center_channel), network.centerChannel?.let { "Ch $it (${network.centerFreqMhz} MHz)" } ?: na, monoValue = true)
        KeyValueRow(stringResource(R.string.label_channel_width), network.channelWidthMhz?.let { "$it MHz" } ?: na, monoValue = true)
        KeyValueRow(stringResource(R.string.label_signal_quality), "${network.qualityPercent}% (${network.rssiDbm} dBm)", monoValue = true)
        KeyValueRow(stringResource(R.string.label_wifi_standard), network.standard.label)
        KeyValueRow(stringResource(R.string.label_security), network.security)
        KeyValueRow(stringResource(R.string.label_first_seen), fmt.format(Date(network.firstSeenMs)), monoValue = true)
        KeyValueRow(stringResource(R.string.label_last_seen), fmt.format(Date(network.lastSeenMs)), monoValue = true)

        HorizontalDivider()
        Text(stringResource(R.string.label_signal_history), style = MaterialTheme.typography.titleSmall)
        MiniRssiSparkline(
            samples = network.rssiHistory,
            lineColor = signalColorForDbm(network.rssiDbm)
        )
    }
}

@Composable
private fun WifiChannelGraphSubScreen(
    wifiState: WifiScannerState,
    onSelectNetwork: (WifiNetwork) -> Unit
) {
    var selectedBand by remember { mutableStateOf(WifiBand.BAND_2_4_GHZ) }
    var minRssiFilter by remember { mutableIntStateOf(-100) }
    var selectedChartAp by remember { mutableStateOf<WifiNetwork?>(null) }

    val bandNetworks = remember(wifiState.networks, selectedBand, minRssiFilter) {
        wifiState.networks.filter { it.band == selectedBand && it.rssiDbm >= minRssiFilter }
    }

    val bandUnsupported = (selectedBand == WifiBand.BAND_5_GHZ && wifiState.hardware.supports5GHz == false) ||
        (selectedBand == WifiBand.BAND_6_GHZ && wifiState.hardware.supports6GHz == false)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            DisclaimerBanner(text = stringResource(R.string.graph_disclaimer))
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(WifiBand.BAND_2_4_GHZ, WifiBand.BAND_5_GHZ, WifiBand.BAND_6_GHZ).forEach { band ->
                    FilterChip(
                        selected = selectedBand == band,
                        onClick = {
                            selectedBand = band
                            selectedChartAp = null
                        },
                        label = { Text(band.label) },
                        modifier = Modifier.testTag("graph_band_${band.name.lowercase()}")
                    )
                }
            }
        }

        if (bandUnsupported) {
            item {
                DisclaimerBanner(
                    text = stringResource(R.string.band_not_supported, selectedBand.label),
                    isWarning = true
                )
            }
        }

        item {
            ChannelSpectrumCanvas(
                band = selectedBand,
                networks = bandNetworks,
                selectedBssid = selectedChartAp?.bssid,
                onSelectNetwork = { selectedChartAp = it }
            )
        }

        // RSSI Filter Slider
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = stringResource(R.string.graph_min_rssi_filter, minRssiFilter),
                        style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = minRssiFilter.toFloat(),
                        onValueChange = { minRssiFilter = it.toInt() },
                        valueRange = -100f..-50f,
                        steps = 9
                    )
                }
            }
        }

        // Selected network inspector directly from chart
        selectedChartAp?.let { ap ->
            item {
                WifiApCard(ap = ap, onClick = { onSelectNetwork(ap) })
            }
        }

        // Temporal signal stability chart
        item {
            TemporalSignalStabilityChart(
                networks = bandNetworks,
                selectedBssid = selectedChartAp?.bssid
            )
        }
    }
}

@Composable
private fun WifiRecommendationsSubScreen(
    wifiState: WifiScannerState,
    recommendations: Map<WifiBand, List<ChannelRecommendation>>,
    regulatoryDomain: RegulatoryDomain,
    language: AppLanguage
) {
    var selectedBand by remember { mutableStateOf(WifiBand.BAND_2_4_GHZ) }
    val list = recommendations[selectedBand].orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            DisclaimerBanner(text = stringResource(R.string.rec_disclaimer))
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(WifiBand.BAND_2_4_GHZ, WifiBand.BAND_5_GHZ, WifiBand.BAND_6_GHZ).forEach { band ->
                        FilterChip(
                            selected = selectedBand == band,
                            onClick = { selectedBand = band },
                            label = { Text(band.label) }
                        )
                    }
                }
                SmallTagBadge(
                    text = if (language == AppLanguage.PT_BR) regulatoryDomain.displayNamePt else regulatoryDomain.displayNameEn,
                    tint = MaterialTheme.colorScheme.secondary
                )
            }
        }

        if (list.isEmpty()) {
            item {
                DisclaimerBanner(
                    text = stringResource(R.string.band_not_supported, selectedBand.label),
                    isWarning = true
                )
            }
        } else {
            items(list, key = { "${it.band}_${it.channel}" }) { rec ->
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
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Canal ${rec.channel}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontFamily = MonoFontFamily
                                )
                                Text(
                                    text = "${rec.centerFreqMhz} MHz",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (rec.isDfs) {
                                    SmallTagBadge("DFS", tint = SpectrumColors.DfsZone)
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "${rec.score}/100",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                GradeBadge(grade = rec.grade)
                            }
                        }

                        SmallTagBadge(
                            text = stringResource(R.string.rec_best_width, rec.recommendedWidthMhz),
                            tint = MaterialTheme.colorScheme.primary
                        )

                        Text(
                            text = if (language == AppLanguage.PT_BR) rec.reasonPt else rec.reasonEn,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (language == AppLanguage.PT_BR) rec.widthTradeoffPt else rec.widthTradeoffEn,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WifiCoexistence24SubScreen(
    wifiState: WifiScannerState,
    btState: BluetoothScannerState,
    coexistence: CoexistenceSummary,
    language: AppLanguage
) {
    val wifi24 = remember(wifiState.networks) {
        wifiState.networks.filter { it.band == WifiBand.BAND_2_4_GHZ }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("coexistence_24_screen"),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            DisclaimerBanner(text = stringResource(R.string.coex_disclaimer))
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.coex_title), style = MaterialTheme.typography.titleMedium)
                        GradeBadge(grade = coexistence.riskLevel)
                    }
                    KeyValueRow(stringResource(R.string.coex_wifi_24), "${coexistence.wifi24Count} (≥ -70 dBm: ${coexistence.wifi24StrongCount})", monoValue = true)
                    KeyValueRow(stringResource(R.string.coex_bt_classic), coexistence.btClassicCount.toString(), monoValue = true)
                    KeyValueRow(stringResource(R.string.coex_bt_ble), coexistence.bleCount.toString(), monoValue = true)
                    KeyValueRow("Wi-Fi 2,4 GHz em 40 MHz", coexistence.wifi24WideChannelCount.toString(), monoValue = true)
                }
            }
        }

        // Findings
        item {
            val findings = if (language == AppLanguage.PT_BR) coexistence.findingsPt else coexistence.findingsEn
            val recs = if (language == AppLanguage.PT_BR) coexistence.recommendationsPt else coexistence.recommendationsEn
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.coex_recommendations), style = MaterialTheme.typography.titleMedium)
                    findings.forEach { f ->
                        Text("• $f", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                    HorizontalDivider()
                    recs.forEach { r ->
                        Text("→ $r", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // 2.4 GHz Wi-Fi list snippet
        item {
            Text(
                text = "${stringResource(R.string.coex_wifi_24)} (${wifi24.size})",
                style = MaterialTheme.typography.titleSmall
            )
        }
        items(wifi24, key = { it.bssid }) { ap ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(if (ap.isHidden) stringResource(R.string.hidden_ssid) else ap.ssid, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Ch ${ap.primaryChannel} • ${ap.frequencyMhz} MHz • ${ap.channelWidthMhz ?: 20} MHz",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SignalPill(rssiDbm = ap.rssiDbm)
                }
            }
        }

        // Nearby Bluetooth list snippet
        item {
            Text(
                text = "${stringResource(R.string.overview_bt_nearby)} (${btState.devices.size})",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        items(btState.devices.take(20), key = { it.address }) { dev ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(dev.name ?: dev.address, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${dev.technology.label} • ${dev.manufacturer ?: stringResource(R.string.unknown)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SignalPill(rssiDbm = dev.rssiDbm)
                }
            }
        }
    }
}
