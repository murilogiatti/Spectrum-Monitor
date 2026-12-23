package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.BluetoothSearching
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.DevicesOther
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.hardware.BluetoothScannerState
import com.example.domain.model.BluetoothCategory
import com.example.domain.model.BluetoothDeviceInfo
import com.example.domain.model.BluetoothTech
import com.example.domain.model.BondStatus
import com.example.ui.components.DisclaimerBanner
import com.example.ui.components.HardwareStatusBanner
import com.example.ui.components.KeyValueRow
import com.example.ui.components.MiniRssiSparkline
import com.example.ui.components.PermissionPromptCard
import com.example.ui.components.SignalPill
import com.example.ui.components.SmallTagBadge
import com.example.ui.components.signalColorForDbm
import com.example.ui.theme.SpectrumColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BluetoothScreen(
    btState: BluetoothScannerState,
    onRequestBtPermissions: () -> Unit,
    onOpenBtSettings: () -> Unit,
    onToggleBleScan: () -> Unit,
    onToggleClassicDiscovery: () -> Unit,
    modifier: Modifier = Modifier
) {
    var techFilter by remember { mutableStateOf<BluetoothTech?>(null) }
    var categoryFilter by remember { mutableStateOf<BluetoothCategory?>(null) }
    var minRssi by remember { mutableIntStateOf(-105) }
    var manufacturerQuery by remember { mutableStateOf("") }
    var selectedDevice by remember { mutableStateOf<BluetoothDeviceInfo?>(null) }

    val filtered = remember(btState.devices, techFilter, categoryFilter, minRssi, manufacturerQuery) {
        val q = manufacturerQuery.trim().lowercase(Locale.getDefault())
        btState.devices.filter { dev ->
            val okTech = techFilter == null || dev.technology == techFilter
            val okCat = categoryFilter == null || dev.category == categoryFilter
            val okRssi = dev.rssiDbm == null || dev.rssiDbm >= minRssi
            val okMfr = q.isEmpty() ||
                (dev.manufacturer?.lowercase(Locale.getDefault())?.contains(q) == true) ||
                (dev.name?.lowercase(Locale.getDefault())?.contains(q) == true) ||
                dev.address.lowercase(Locale.getDefault()).contains(q)
            okTech && okCat && okRssi && okMfr
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("bluetooth_screen"),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!btState.hasScanPermission) {
            item {
                PermissionPromptCard(
                    title = stringResource(R.string.perm_bt_title),
                    rationale = stringResource(R.string.perm_bt_rationale),
                    buttonLabel = stringResource(R.string.grant_permissions),
                    onGrantClick = onRequestBtPermissions,
                    testTag = "bt_grant_perm_btn"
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

        // Separate BLE & Classic scan controls
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onToggleBleScan,
                            enabled = btState.hasScanPermission && btState.isBluetoothEnabled && btState.hasBleHardware,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("bt_ble_scan_button")
                        ) {
                            Icon(
                                imageVector = if (btState.isBleScanning) Icons.Outlined.Stop else Icons.Outlined.BluetoothSearching,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (btState.isBleScanning) stringResource(R.string.bt_stop_scan) else stringResource(R.string.bt_scan_ble),
                                modifier = Modifier.padding(start = 6.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onToggleClassicDiscovery,
                            enabled = btState.hasScanPermission && btState.isBluetoothEnabled && btState.hasBluetoothHardware,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("bt_classic_scan_button")
                        ) {
                            Icon(
                                imageVector = if (btState.isClassicDiscovering) Icons.Outlined.Stop else Icons.Outlined.Bluetooth,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (btState.isClassicDiscovering) stringResource(R.string.stop) else stringResource(R.string.bt_scan_classic),
                                modifier = Modifier.padding(start = 6.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Technology filter chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = techFilter == null,
                            onClick = { techFilter = null },
                            label = { Text("${stringResource(R.string.bt_filter_all)} (${btState.devices.size})") }
                        )
                        listOf(BluetoothTech.BLE, BluetoothTech.CLASSIC, BluetoothTech.DUAL).forEach { t ->
                            FilterChip(
                                selected = techFilter == t,
                                onClick = { techFilter = t },
                                label = { Text(t.label) }
                            )
                        }
                    }

                    // Category filter chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = categoryFilter == null,
                            onClick = { categoryFilter = null },
                            label = { Text(stringResource(R.string.all)) }
                        )
                        BluetoothCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = categoryFilter == cat,
                                onClick = { categoryFilter = if (categoryFilter == cat) null else cat },
                                label = { Text(categoryLabel(cat)) }
                            )
                        }
                    }

                    // Manufacturer / Name search
                    OutlinedTextField(
                        value = manufacturerQuery,
                        onValueChange = { manufacturerQuery = it },
                        label = { Text(stringResource(R.string.label_manufacturer)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bt_filter_input")
                    )

                    // RSSI Threshold
                    Column {
                        Text(
                            text = stringResource(R.string.graph_min_rssi_filter, minRssi),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = minRssi.toFloat(),
                            onValueChange = { minRssi = it.toInt() },
                            valueRange = -105f..-45f,
                            steps = 11
                        )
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
                        Icon(Icons.Outlined.Bluetooth, contentDescription = null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(stringResource(R.string.bt_empty_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.bt_empty_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        } else {
            items(filtered, key = { it.address }) { dev ->
                BluetoothDeviceCard(device = dev, onClick = { selectedDevice = dev })
            }
        }
    }

    selectedDevice?.let { dev ->
        ModalBottomSheet(onDismissRequest = { selectedDevice = null }) {
            BluetoothDeviceDetailSheet(device = dev)
        }
    }
}

@Composable
private fun BluetoothDeviceCard(
    device: BluetoothDeviceInfo,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = categoryIcon(device.category),
                        contentDescription = categoryLabel(device.category),
                        tint = if (device.technology == BluetoothTech.BLE) SpectrumColors.BluetoothBle else SpectrumColors.BluetoothClassic,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = device.name ?: categoryLabel(device.category),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = device.address + (device.manufacturer?.let { " • $it" } ?: ""),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                SignalPill(rssiDbm = device.rssiDbm)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                SmallTagBadge(device.technology.label, tint = SpectrumColors.BluetoothBle)
                SmallTagBadge(categoryLabel(device.category), tint = MaterialTheme.colorScheme.secondary)
                if (device.isRandomizedAddress) {
                    SmallTagBadge(stringResource(R.string.bt_random_addr_badge), tint = MaterialTheme.colorScheme.tertiary)
                }
                if (device.bondStatus == BondStatus.BONDED) {
                    SmallTagBadge(stringResource(R.string.bt_bond_bonded), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun BluetoothDeviceDetailSheet(device: BluetoothDeviceInfo) {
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
            Text(text = device.name ?: categoryLabel(device.category), style = MaterialTheme.typography.titleLarge)
            SignalPill(rssiDbm = device.rssiDbm)
        }

        if (device.isRandomizedAddress) {
            DisclaimerBanner(text = stringResource(R.string.bt_random_addr_note))
        }

        HorizontalDivider()
        KeyValueRow("Bluetooth MAC", "${device.address} (${device.addressType.name})", monoValue = true)
        KeyValueRow(stringResource(R.string.label_manufacturer), device.manufacturer ?: stringResource(R.string.unknown))
        KeyValueRow("Tecnologia", device.technology.label)
        KeyValueRow("Categoria", categoryLabel(device.category))
        KeyValueRow("Tipo / Classe", device.deviceTypeLabel ?: na)
        KeyValueRow(stringResource(R.string.bt_tx_power), device.txPowerDbm?.let { "$it dBm" } ?: na, monoValue = true)
        KeyValueRow(
            stringResource(R.string.bt_bond_status),
            when (device.bondStatus) {
                BondStatus.BONDED -> stringResource(R.string.bt_bond_bonded)
                BondStatus.BONDING -> stringResource(R.string.bt_bond_bonding)
                BondStatus.NONE -> stringResource(R.string.bt_bond_none)
                BondStatus.UNAVAILABLE -> na
            }
        )
        KeyValueRow(stringResource(R.string.label_first_seen), fmt.format(Date(device.firstSeenMs)), monoValue = true)
        KeyValueRow(stringResource(R.string.label_last_seen), fmt.format(Date(device.lastSeenMs)), monoValue = true)

        if (device.serviceUuids.isNotEmpty()) {
            HorizontalDivider()
            Text(stringResource(R.string.bt_service_uuids), style = MaterialTheme.typography.titleSmall)
            Text(
                text = device.serviceUuids.joinToString("\n"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (!device.advertisingDataSummary.isNullOrBlank()) {
            HorizontalDivider()
            Text(stringResource(R.string.bt_adv_data), style = MaterialTheme.typography.titleSmall)
            Text(
                text = device.advertisingDataSummary,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        HorizontalDivider()
        Text(stringResource(R.string.label_signal_history), style = MaterialTheme.typography.titleSmall)
        MiniRssiSparkline(
            samples = device.rssiHistory,
            lineColor = signalColorForDbm(device.rssiDbm)
        )
    }
}

@Composable
fun categoryLabel(category: BluetoothCategory): String = when (category) {
    BluetoothCategory.SMARTPHONE -> stringResource(R.string.bt_category_smartphone)
    BluetoothCategory.HEADPHONES -> stringResource(R.string.bt_category_headphones)
    BluetoothCategory.SMARTWATCH -> stringResource(R.string.bt_category_smartwatch)
    BluetoothCategory.TV -> stringResource(R.string.bt_category_tv)
    BluetoothCategory.COMPUTER -> stringResource(R.string.bt_category_computer)
    BluetoothCategory.GAMEPAD -> stringResource(R.string.bt_category_gamepad)
    BluetoothCategory.IOT -> stringResource(R.string.bt_category_iot)
    BluetoothCategory.BEACON -> stringResource(R.string.bt_category_beacon)
    BluetoothCategory.UNKNOWN -> stringResource(R.string.bt_category_unknown)
}

fun categoryIcon(category: BluetoothCategory): ImageVector = when (category) {
    BluetoothCategory.SMARTPHONE -> Icons.Outlined.Smartphone
    BluetoothCategory.HEADPHONES -> Icons.Outlined.Headphones
    BluetoothCategory.SMARTWATCH -> Icons.Outlined.Watch
    BluetoothCategory.TV -> Icons.Outlined.Tv
    BluetoothCategory.COMPUTER -> Icons.Outlined.Computer
    BluetoothCategory.GAMEPAD -> Icons.Outlined.SportsEsports
    BluetoothCategory.IOT -> Icons.Outlined.Sensors
    BluetoothCategory.BEACON -> Icons.Outlined.BluetoothSearching
    BluetoothCategory.UNKNOWN -> Icons.Outlined.DevicesOther
}
