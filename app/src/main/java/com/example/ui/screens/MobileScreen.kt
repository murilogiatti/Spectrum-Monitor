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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CellTower
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SimCard
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.domain.engine.CellularBandMath
import com.example.domain.model.CellularGeneration
import com.example.domain.model.MobileNetworkState
import com.example.domain.model.SimCellularInfo
import com.example.ui.components.CellularRfHistoryChart
import com.example.ui.components.CellularTowersBarChart
import com.example.ui.components.DisclaimerBanner
import com.example.ui.components.FitButton
import com.example.ui.components.HardwareStatusBanner
import com.example.ui.components.KeyValueRow
import com.example.ui.components.PermissionPromptCard
import com.example.ui.components.RfArcGauge
import com.example.ui.components.SignalPill
import com.example.ui.components.SmallTagBadge
import com.example.ui.components.cellularRsrpColor
import com.example.ui.theme.LocalSignalPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SpectrumColors

@Composable
fun MobileScreen(
    mobileState: MobileNetworkState,
    onRequestMobilePermissions: () -> Unit,
    onRefreshMobile: () -> Unit,
    modifier: Modifier = Modifier
) {
    val na = stringResource(R.string.not_available_device)
    val sims = mobileState.activeSims
    var selectedSubId by remember(sims.map { it.subscriptionId }) {
        mutableIntStateOf(
            sims.firstOrNull { it.isDefaultData }?.subscriptionId
                ?: sims.firstOrNull()?.subscriptionId
                ?: -1
        )
    }
    val selectedSim = sims.firstOrNull { it.subscriptionId == selectedSubId } ?: sims.firstOrNull()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("mobile_screen"),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header + Refresh action
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.mobile_title),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (sims.isNotEmpty()) {
                        Text(
                            text = "${sims.size} SIM/eSIM",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                FitButton(
                    text = stringResource(R.string.refresh),
                    icon = Icons.Outlined.Refresh,
                    onClick = onRefreshMobile,
                    enabled = mobileState.hasTelephonyHardware,
                    modifier = Modifier.testTag("mobile_refresh_btn")
                )
            }
        }

        item {
            DisclaimerBanner(text = stringResource(R.string.mobile_disclaimer))
        }

        if (!mobileState.hasTelephonyHardware) {
            item {
                HardwareStatusBanner(
                    title = stringResource(R.string.nav_mobile),
                    description = stringResource(R.string.mobile_unavailable_desc),
                    actionLabel = null,
                    onActionClick = null
                )
            }
        } else if (!mobileState.hasPhoneStatePermission || !mobileState.hasLocationPermission) {
            item {
                PermissionPromptCard(
                    title = stringResource(R.string.perm_mobile_title),
                    rationale = stringResource(R.string.perm_mobile_rationale),
                    buttonLabel = stringResource(R.string.grant_permissions),
                    onGrantClick = onRequestMobilePermissions,
                    testTag = "mobile_grant_perm_btn"
                )
            }
        }

        if (mobileState.hasTelephonyHardware && sims.isEmpty()) {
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
                            imageVector = Icons.Outlined.SimCard,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(stringResource(R.string.mobile_no_sim_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = stringResource(R.string.mobile_no_sim_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else if (sims.isNotEmpty()) {
            // Active SIM / eSIM overview list (each active SIM & eSIM shown individually)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (sims.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            sims.forEach { sim ->
                                val kind = if (sim.isEmbeddedEsim) {
                                    stringResource(R.string.mobile_esim_badge)
                                } else {
                                    stringResource(R.string.mobile_physical_sim_badge)
                                }
                                FilterChip(
                                    selected = sim.subscriptionId == selectedSim?.subscriptionId,
                                    onClick = { selectedSubId = sim.subscriptionId },
                                    label = {
                                        Text(
                                            text = "SIM ${sim.slotIndex + 1} • ${sim.carrierName} ($kind)",
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.testTag("mobile_sim_chip_${sim.subscriptionId}")
                                )
                            }
                        }
                    }

                    sims.forEach { sim ->
                        val isSelected = sim.subscriptionId == selectedSim?.subscriptionId
                        SimSummaryCard(
                            sim = sim,
                            isSelected = isSelected,
                            onClick = { selectedSubId = sim.subscriptionId }
                        )
                    }
                }
            }

            // Detailed RF telemetry & charts for the selected SIM / eSIM
            selectedSim?.let { sim ->
                // Real-time RF Arc Gauges (RSRP / RSRQ / SINR)
                item {
                    val palette = LocalSignalPalette.current
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${stringResource(R.string.mobile_rf_gauges_title)} • SIM ${sim.slotIndex + 1}",
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                SmallTagBadge(
                                    text = sim.generation.label,
                                    tint = generationColor(sim.generation)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RfArcGauge(
                                    label = "RSRP",
                                    valueText = sim.rsrpDbm?.let { "$it dBm" } ?: "N/D",
                                    normalized = CellularBandMath.rsrpToNormalized(sim.rsrpDbm),
                                    accentColor = cellularRsrpColor(sim.rsrpDbm),
                                    modifier = Modifier.weight(1f)
                                )
                                RfArcGauge(
                                    label = "RSRQ",
                                    valueText = sim.rsrqDb?.let { "$it dB" } ?: "N/D",
                                    normalized = CellularBandMath.rsrqToNormalized(sim.rsrqDb),
                                    accentColor = SpectrumColors.Band6,
                                    modifier = Modifier.weight(1f)
                                )
                                RfArcGauge(
                                    label = "SINR",
                                    valueText = sim.sinrDb?.let { "$it dB" } ?: "N/D",
                                    normalized = CellularBandMath.sinrToNormalized(sim.sinrDb),
                                    accentColor = palette.excellent,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // Multi-line live RF History Chart
                item {
                    CellularRfHistoryChart(samples = sim.rfHistory)
                }

                // Serving vs Neighboring Towers Bar Chart
                if (sim.servingCell != null || sim.neighborCells.isNotEmpty()) {
                    item {
                        CellularTowersBarChart(
                            servingCell = sim.servingCell,
                            neighborCells = sim.neighborCells
                        )
                    }
                }

                // Serving Cell Technical Details
                item {
                    val cell = sim.servingCell
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CellTower,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.mobile_serving_cell),
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                                SignalPill(rssiDbm = sim.rsrpDbm, isCellularRsrp = true)
                            }
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            KeyValueRow(stringResource(R.string.mobile_carrier), sim.carrierName)
                            KeyValueRow(
                                stringResource(R.string.mobile_network_type),
                                "${sim.generation.label} (${sim.dataNetworkTypeName})"
                            )
                            KeyValueRow(
                                stringResource(R.string.mobile_mcc_mnc),
                                if (sim.mcc != null || sim.mnc != null) "${sim.mcc ?: "-"} / ${sim.mnc ?: "-"}" else na,
                                monoValue = true
                            )
                            KeyValueRow(
                                stringResource(R.string.mobile_band_freq),
                                if (cell?.bandLabel != null && cell.frequencyMhz != null) {
                                    "${cell.bandLabel} • ${cell.frequencyMhz} MHz"
                                } else cell?.bandLabel ?: na,
                                monoValue = true
                            )
                            KeyValueRow(
                                stringResource(R.string.mobile_channel_arfcn),
                                cell?.arfcn?.toString() ?: na,
                                monoValue = true
                            )
                            KeyValueRow(
                                stringResource(R.string.mobile_pci),
                                cell?.pci?.toString() ?: na,
                                monoValue = true
                            )
                            KeyValueRow(
                                stringResource(R.string.mobile_bandwidth),
                                cell?.bandwidthKhz?.let { "${it / 1000.0} MHz" } ?: na,
                                monoValue = true
                            )
                            KeyValueRow(
                                stringResource(R.string.mobile_tac_ci),
                                if (cell?.tac != null || cell?.cellId != null) {
                                    "TAC ${cell.tac ?: "-"} / CI ${cell.cellId ?: "-"}"
                                } else na,
                                monoValue = true
                            )
                            KeyValueRow(
                                stringResource(R.string.mobile_timing_advance),
                                if (cell?.timingAdvance != null || cell?.cqi != null) {
                                    "TA ${cell.timingAdvance ?: "-"} / CQI ${cell.cqi ?: "-"}"
                                } else na,
                                monoValue = true
                            )
                        }
                    }
                }

                // Neighboring Cells List
                if (sim.neighborCells.isNotEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "${stringResource(R.string.mobile_neighbor_cells)} (${sim.neighborCells.size})",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                sim.neighborCells.take(10).forEachIndexed { idx, cell ->
                                    if (idx > 0) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${cell.technology} • PCI ${cell.pci ?: "-"} • ${cell.bandLabel ?: "N/D"}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontFamily = MonoFontFamily
                                            )
                                            Text(
                                                text = "ARFCN ${cell.arfcn ?: "-"} • ${cell.frequencyMhz?.let { "$it MHz" } ?: "Freq N/D"} • RSRQ ${cell.rsrqDb?.let { "$it dB" } ?: "N/D"}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        SignalPill(rssiDbm = cell.rsrpDbm, isCellularRsrp = true)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Active Cellular Data Link Card
        item {
            val link = mobileState.dataLink
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.mobile_data_link), style = MaterialTheme.typography.titleMedium)
                        SmallTagBadge(
                            text = if (link.isActiveCellularData) {
                                stringResource(R.string.mobile_active_data_badge)
                            } else {
                                "Standby"
                            },
                            tint = if (link.isActiveCellularData) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    KeyValueRow(
                        stringResource(R.string.diag_local_ip),
                        link.localIps.joinToString("\n").ifBlank { na },
                        monoValue = true
                    )
                    KeyValueRow(
                        stringResource(R.string.diag_dns),
                        link.dnsServers.joinToString(", ").ifBlank { na },
                        monoValue = true
                    )
                    val bwEst = if (link.downstreamKbps != null || link.upstreamKbps != null) {
                        val dl = link.downstreamKbps?.let { String.format("%.1f", it / 1000.0) } ?: "-"
                        val ul = link.upstreamKbps?.let { String.format("%.1f", it / 1000.0) } ?: "-"
                        "↓ $dl / ↑ $ul Mbps (${stringResource(R.string.estimate_badge)})"
                    } else {
                        na
                    }
                    KeyValueRow(stringResource(R.string.mobile_est_bw), bwEst, monoValue = true)
                }
            }
        }
    }
}

@Composable
private fun SimSummaryCard(
    sim: SimCellularInfo,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val genColor = generationColor(sim.generation)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("mobile_sim_card_${sim.subscriptionId}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Slot ${sim.slotIndex + 1} • ${sim.carrierName}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (sim.displayName != sim.carrierName && sim.displayName.isNotBlank()) {
                        Text(
                            text = sim.displayName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                SignalPill(rssiDbm = sim.rsrpDbm, isCellularRsrp = true)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SmallTagBadge(text = sim.generation.label, tint = genColor)
                SmallTagBadge(
                    text = if (sim.isEmbeddedEsim) {
                        stringResource(R.string.mobile_esim_badge)
                    } else {
                        stringResource(R.string.mobile_physical_sim_badge)
                    },
                    tint = MaterialTheme.colorScheme.secondary
                )
                if (sim.isDefaultData) {
                    SmallTagBadge(
                        text = stringResource(R.string.mobile_active_data_badge),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                if (sim.isRoaming) {
                    SmallTagBadge(
                        text = stringResource(R.string.mobile_roaming_badge),
                        tint = LocalSignalPalette.current.fair
                    )
                }
                sim.servingCell?.bandLabel?.let { band ->
                    val freqTxt = sim.servingCell.frequencyMhz?.let { " (${it.toInt()} MHz)" }.orEmpty()
                    SmallTagBadge(text = "$band$freqTxt", tint = SpectrumColors.Band5)
                }
            }
        }
    }
}

@Composable
private fun generationColor(gen: CellularGeneration) = when (gen) {
    CellularGeneration.NR_5G_SA, CellularGeneration.NR_5G_NSA -> SpectrumColors.Band6
    CellularGeneration.LTE_4G_PLUS, CellularGeneration.LTE_4G -> SpectrumColors.Band5
    CellularGeneration.WCDMA_3G -> SpectrumColors.Band24
    CellularGeneration.GSM_2G -> LocalSignalPalette.current.fair
    CellularGeneration.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
}
