package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.BenchmarkResultEntity
import com.example.data.network.LanBenchmarkEngine
import com.example.domain.engine.WifiChannelMath
import com.example.domain.model.AppLanguage
import com.example.domain.model.BenchmarkDirection
import com.example.domain.model.BenchmarkLiveResult
import com.example.domain.model.BenchmarkProtocol
import com.example.domain.model.ConnectionDiagnostics
import com.example.domain.model.NetworkTopology
import com.example.ui.components.BenchmarkComparisonBarChart
import com.example.ui.components.ConnectionDualTelemetryChart
import com.example.ui.components.DisclaimerBanner
import com.example.ui.components.FitButton
import com.example.ui.components.FitOutlinedButton
import com.example.ui.components.KeyValueRow
import com.example.ui.components.SignalPill
import com.example.ui.components.SmallTagBadge
import com.example.ui.components.TopologyComparisonBarChart
import com.example.ui.theme.MonoFontFamily
import com.example.ui.viewmodel.CalculatorUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DiagnosticsSubTab {
    CONNECTION,
    BENCHMARK,
    CALCULATOR
}

@Composable
fun DiagnosticsScreen(
    diagnostics: ConnectionDiagnostics,
    isProbingLatency: Boolean,
    benchmarkLive: BenchmarkLiveResult,
    peerServerRunning: Boolean,
    savedBenchmarks: List<BenchmarkResultEntity>,
    calculatorState: CalculatorUiState,
    language: AppLanguage,
    onProbeLatency: (String?, Int) -> Unit,
    onRunBenchmark: (String, Int, BenchmarkProtocol, BenchmarkDirection, Int) -> Unit,
    onCancelBenchmark: () -> Unit,
    onTogglePeerServer: (Int) -> Unit,
    onDeleteBenchmark: (Long) -> Unit,
    onUpdateCalculator: (Float, Float, Int, Float, NetworkTopology) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableStateOf(DiagnosticsSubTab.CONNECTION) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("diagnostics_screen")
    ) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            val tabs = listOf(
                DiagnosticsSubTab.CONNECTION to stringResource(R.string.diag_tab_connection),
                DiagnosticsSubTab.BENCHMARK to stringResource(R.string.diag_tab_benchmark),
                DiagnosticsSubTab.CALCULATOR to stringResource(R.string.diag_tab_calculator)
            )
            tabs.forEachIndexed { idx, (tab, label) ->
                SegmentedButton(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    shape = SegmentedButtonDefaults.itemShape(idx, tabs.size),
                    modifier = Modifier.testTag("diag_subtab_${tab.name.lowercase()}")
                ) {
                    Text(
                        text = label,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }

        when (activeTab) {
            DiagnosticsSubTab.CONNECTION -> ConnectionSubScreen(
                diagnostics = diagnostics,
                isProbingLatency = isProbingLatency,
                onProbeGateway = { onProbeLatency(diagnostics.gatewayIp, 80) }
            )
            DiagnosticsSubTab.BENCHMARK -> LanBenchmarkSubScreen(
                diagnostics = diagnostics,
                liveResult = benchmarkLive,
                peerServerRunning = peerServerRunning,
                savedBenchmarks = savedBenchmarks,
                language = language,
                onRunBenchmark = onRunBenchmark,
                onCancelBenchmark = onCancelBenchmark,
                onProbeLatency = onProbeLatency,
                onTogglePeerServer = onTogglePeerServer,
                onDeleteBenchmark = onDeleteBenchmark
            )
            DiagnosticsSubTab.CALCULATOR -> WifiCalculatorSubScreen(
                state = calculatorState,
                language = language,
                onUpdate = onUpdateCalculator
            )
        }
    }
}

@Composable
private fun ConnectionSubScreen(
    diagnostics: ConnectionDiagnostics,
    isProbingLatency: Boolean,
    onProbeGateway: () -> Unit
) {
    val na = stringResource(R.string.not_available_device)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            DisclaimerBanner(text = stringResource(R.string.diag_phy_vs_real_note))
        }

        if (!diagnostics.isConnectedWifi) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = stringResource(R.string.overview_no_wifi_conn),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        } else {
            // Link & Radio details
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(diagnostics.ssid ?: na, style = MaterialTheme.typography.titleLarge)
                            SignalPill(rssiDbm = diagnostics.rssiDbm)
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        KeyValueRow(stringResource(R.string.label_bssid), diagnostics.bssid ?: na, monoValue = true)
                        KeyValueRow(stringResource(R.string.label_manufacturer), diagnostics.apManufacturer ?: stringResource(R.string.unknown))
                        KeyValueRow(stringResource(R.string.label_wifi_standard), diagnostics.wifiStandard.label)
                        KeyValueRow(
                            stringResource(R.string.label_frequency),
                            diagnostics.frequencyMhz?.let { "$it MHz (${diagnostics.band.label}, Ch ${diagnostics.primaryChannel ?: "-"})" } ?: na,
                            monoValue = true
                        )
                        KeyValueRow(
                            stringResource(R.string.label_channel_width),
                            diagnostics.channelWidthMhz?.let { "$it MHz" } ?: na,
                            monoValue = true
                        )
                        KeyValueRow(
                            stringResource(R.string.label_signal_quality),
                            diagnostics.qualityPercent?.let { "$it% (${diagnostics.rssiDbm} dBm)" } ?: na,
                            monoValue = true
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        KeyValueRow(
                            stringResource(R.string.diag_tx_phy),
                            diagnostics.txLinkSpeedMbps?.let { "$it Mbps (PHY)" } ?: na,
                            monoValue = true
                        )
                        KeyValueRow(
                            stringResource(R.string.diag_rx_phy),
                            diagnostics.rxLinkSpeedMbps?.let { "$it Mbps (PHY)" } ?: na,
                            monoValue = true
                        )
                        KeyValueRow(
                            stringResource(R.string.diag_max_theoretical),
                            if (diagnostics.maxSupportedTxMbps != null || diagnostics.maxSupportedRxMbps != null) {
                                "TX ${diagnostics.maxSupportedTxMbps ?: "-"} / RX ${diagnostics.maxSupportedRxMbps ?: "-"} Mbps"
                            } else na,
                            monoValue = true
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        KeyValueRow(
                            stringResource(R.string.diag_local_ip),
                            diagnostics.localIpAddresses.joinToString("\n").ifBlank { na },
                            monoValue = true
                        )
                        KeyValueRow(stringResource(R.string.diag_gateway), diagnostics.gatewayIp ?: na, monoValue = true)
                        KeyValueRow(
                            stringResource(R.string.diag_dns),
                            diagnostics.dnsServers.joinToString(", ").ifBlank { na },
                            monoValue = true
                        )
                    }
                }
            }

            // Latency / Jitter / Packet Loss Card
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
                            Text("Latência / Jitter / Perda", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            FitButton(
                                text = if (isProbingLatency) stringResource(R.string.scanning) else stringResource(R.string.diag_test_gateway),
                                icon = Icons.Outlined.NetworkCheck,
                                onClick = onProbeGateway,
                                enabled = !isProbingLatency && !diagnostics.gatewayIp.isNullOrBlank(),
                                modifier = Modifier.testTag("diag_probe_gateway_btn")
                            )
                        }

                        val stats = diagnostics.latencyStats
                        if (stats != null) {
                            KeyValueRow("Destino (${stats.methodUsed})", stats.targetHost, monoValue = true)
                            KeyValueRow(
                                stringResource(R.string.diag_latency),
                                stats.avgMs?.let { "$it ms (min ${stats.minMs} / max ${stats.maxMs} ms)" } ?: na,
                                monoValue = true
                            )
                            KeyValueRow(
                                stringResource(R.string.diag_jitter),
                                stats.jitterMs?.let { "$it ms" } ?: na,
                                monoValue = true
                            )
                            KeyValueRow(
                                stringResource(R.string.diag_packet_loss),
                                "${stats.packetLossPercent}% (${stats.samplesReceived}/${stats.samplesSent})",
                                monoValue = true
                            )
                        }
                    }
                }
            }

            // Dual RSSI + PHY live telemetry chart
            item {
                ConnectionDualTelemetryChart(history = diagnostics.qualityHistory)
            }
        }
    }
}

@Composable
private fun LanBenchmarkSubScreen(
    diagnostics: ConnectionDiagnostics,
    liveResult: BenchmarkLiveResult,
    peerServerRunning: Boolean,
    savedBenchmarks: List<BenchmarkResultEntity>,
    language: AppLanguage,
    onRunBenchmark: (String, Int, BenchmarkProtocol, BenchmarkDirection, Int) -> Unit,
    onCancelBenchmark: () -> Unit,
    onProbeLatency: (String?, Int) -> Unit,
    onTogglePeerServer: (Int) -> Unit,
    onDeleteBenchmark: (Long) -> Unit
) {
    var host by remember(diagnostics.gatewayIp) { mutableStateOf(diagnostics.gatewayIp ?: "192.168.1.1") }
    var protocol by remember { mutableStateOf(BenchmarkProtocol.IPERF3_TCP) }
    var portText by remember(protocol) {
        mutableStateOf(
            if (protocol == BenchmarkProtocol.IPERF3_TCP || protocol == BenchmarkProtocol.IPERF3_UDP) {
                LanBenchmarkEngine.DEFAULT_IPERF3_PORT.toString()
            } else {
                LanBenchmarkEngine.DEFAULT_PEER_PORT.toString()
            }
        )
    }
    var direction by remember { mutableStateOf(BenchmarkDirection.BIDIRECTIONAL) }
    var durationSec by remember { mutableIntStateOf(6) }
    val fmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            DisclaimerBanner(text = stringResource(R.string.bench_manual_warning), isWarning = true)
        }

        // Benchmark Config Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = host,
                            onValueChange = { host = it },
                            label = { Text(stringResource(R.string.bench_host_label)) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(0.68f)
                                .testTag("bench_host_input")
                        )
                        OutlinedTextField(
                            value = portText,
                            onValueChange = { portText = it.filter { c -> c.isDigit() } },
                            label = { Text(stringResource(R.string.bench_port_label)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(0.32f)
                                .testTag("bench_port_input")
                        )
                    }

                    Text(stringResource(R.string.bench_protocol_label), style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BenchmarkProtocol.entries.take(2).forEach { p ->
                            FilterChip(
                                selected = protocol == p,
                                onClick = { protocol = p },
                                label = { Text(p.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BenchmarkProtocol.entries.drop(2).forEach { p ->
                            FilterChip(
                                selected = protocol == p,
                                onClick = { protocol = p },
                                label = { Text(p.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Text(stringResource(R.string.bench_direction_label), style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BenchmarkDirection.entries.forEach { dir ->
                            val dirLabel = when (dir) {
                                BenchmarkDirection.UPLOAD -> stringResource(R.string.bench_dir_upload)
                                BenchmarkDirection.DOWNLOAD -> stringResource(R.string.bench_dir_download)
                                BenchmarkDirection.BIDIRECTIONAL -> stringResource(R.string.bench_dir_bidir)
                            }
                            FilterChip(
                                selected = direction == dir,
                                onClick = { direction = dir },
                                label = { Text(dirLabel, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Column {
                        Text("${stringResource(R.string.bench_duration_label)}: ${durationSec}s", style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = durationSec.toFloat(),
                            onValueChange = { durationSec = it.toInt() },
                            valueRange = 2f..30f,
                            steps = 13
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (liveResult.isRunning) {
                            FitButton(
                                text = stringResource(R.string.stop),
                                icon = Icons.Outlined.Stop,
                                onClick = onCancelBenchmark,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("bench_cancel_btn")
                            )
                        } else {
                            FitButton(
                                text = stringResource(R.string.bench_run_transfer),
                                icon = Icons.Outlined.PlayArrow,
                                onClick = {
                                    val port = portText.toIntOrNull() ?: LanBenchmarkEngine.DEFAULT_IPERF3_PORT
                                    onRunBenchmark(host, port, protocol, direction, durationSec)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("bench_start_btn")
                            )
                        }

                        FitOutlinedButton(
                            text = stringResource(R.string.bench_run_latency),
                            onClick = {
                                val port = portText.toIntOrNull() ?: 80
                                onProbeLatency(host, port)
                            },
                            enabled = !liveResult.isRunning,
                            modifier = Modifier.testTag("bench_latency_btn")
                        )
                    }

                    if (liveResult.isRunning || liveResult.statusMessage.isNotBlank() || liveResult.errorMessage != null) {
                        HorizontalDivider()
                        if (liveResult.isRunning) {
                            LinearProgressIndicator(
                                progress = { liveResult.progressFraction },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Text(
                            text = liveResult.errorMessage ?: liveResult.statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (liveResult.errorMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                        liveResult.uploadMbps?.let { up ->
                            SpeedTripletRow("Upload", up)
                        }
                        liveResult.downloadMbps?.let { down ->
                            SpeedTripletRow("Download", down)
                        }
                        liveResult.jitterMs?.let { j ->
                            KeyValueRow(stringResource(R.string.diag_jitter), "$j ms", monoValue = true)
                        }
                        liveResult.packetLossPercent?.let { l ->
                            KeyValueRow(stringResource(R.string.diag_packet_loss), "$l%", monoValue = true)
                        }
                    }
                }
            }
        }

        // Built-in Local Peer Server card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(stringResource(R.string.bench_peer_server_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = stringResource(R.string.bench_peer_server_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (peerServerRunning) {
                            val myIp = diagnostics.localIpAddresses.firstOrNull() ?: "0.0.0.0"
                            SmallTagBadge("Escutando em $myIp:${LanBenchmarkEngine.DEFAULT_PEER_PORT} (TCP/UDP)")
                        }
                    }
                    Switch(
                        checked = peerServerRunning,
                        onCheckedChange = { onTogglePeerServer(LanBenchmarkEngine.DEFAULT_PEER_PORT) },
                        modifier = Modifier.testTag("bench_peer_server_switch")
                    )
                }
            }
        }

        // Saved benchmarks visual comparison chart & list
        if (savedBenchmarks.isNotEmpty()) {
            item {
                BenchmarkComparisonBarChart(benchmarks = savedBenchmarks)
            }
        }
        item {
            Text(
                text = "${stringResource(R.string.bench_saved_results)} (${savedBenchmarks.size})",
                style = MaterialTheme.typography.titleSmall
            )
        }
        items(savedBenchmarks, key = { it.id }) { item ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${item.protocol} • ${item.targetHost}:${item.targetPort}",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "${fmt.format(Date(item.timestampMs))} • ${item.ssid ?: "LAN"} • ${item.band ?: ""} • ${item.channelWidthMhz?.let { "${it} MHz" } ?: "Width N/D"} • PHY ${item.phyRateMbps ?: "-"} Mbps",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onDeleteBenchmark(item.id) }) {
                            Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.delete), modifier = Modifier.size(20.dp))
                        }
                    }
                    item.uploadMbps?.let { SpeedTripletRow("UP", it) }
                    item.downloadMbps?.let { SpeedTripletRow("DOWN", it) }
                    if (item.latencyMs != null || item.jitterMs != null || item.packetLossPercent != null) {
                        Text(
                            text = "RTT: ${item.latencyMs ?: "-"} ms • Jitter: ${item.jitterMs ?: "-"} ms • Perda: ${item.packetLossPercent ?: "-"}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedTripletRow(label: String, mbps: Double) {
    val mbpsRound = WifiChannelMath.roundOneDecimal(mbps)
    val mBps = WifiChannelMath.roundOneDecimal(WifiChannelMath.formatMbpsToMBps(mbps))
    val miBps = WifiChannelMath.roundOneDecimal(WifiChannelMath.formatMbpsToMiBps(mbps))
    KeyValueRow(label, "$mbpsRound Mbps  |  $mBps MB/s  |  $miBps MiB/s", monoValue = true)
}

@Composable
private fun WifiCalculatorSubScreen(
    state: CalculatorUiState,
    language: AppLanguage,
    onUpdate: (Float, Float, Int, Float, NetworkTopology) -> Unit
) {
    val result = state.result
    val selected = result.selectedEstimate

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("calculator_screen"),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            DisclaimerBanner(text = stringResource(R.string.calc_disclaimer))
        }

        // Inputs Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${stringResource(R.string.calc_phy_a)}: ${state.phyAMbps.toInt()} Mbps", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = state.phyAMbps,
                        onValueChange = { onUpdate(it, state.phyBMbps, state.wifiEfficiencyPercent, state.fileSizeMB, state.selectedTopology) },
                        valueRange = 54f..2400f
                    )

                    Text("${stringResource(R.string.calc_phy_b)}: ${state.phyBMbps.toInt()} Mbps", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = state.phyBMbps,
                        onValueChange = { onUpdate(state.phyAMbps, it, state.wifiEfficiencyPercent, state.fileSizeMB, state.selectedTopology) },
                        valueRange = 54f..2400f
                    )

                    Text(stringResource(R.string.calc_efficiency, state.wifiEfficiencyPercent), style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = state.wifiEfficiencyPercent.toFloat(),
                        onValueChange = { onUpdate(state.phyAMbps, state.phyBMbps, it.toInt(), state.fileSizeMB, state.selectedTopology) },
                        valueRange = 25f..85f
                    )

                    Text("${stringResource(R.string.calc_file_size)}: ${state.fileSizeMB.toInt()} MB", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = state.fileSizeMB,
                        onValueChange = { onUpdate(state.phyAMbps, state.phyBMbps, state.wifiEfficiencyPercent, it, state.selectedTopology) },
                        valueRange = 100f..20000f
                    )

                    HorizontalDivider()
                    Text(stringResource(R.string.calc_topology), style = MaterialTheme.typography.titleSmall)
                    NetworkTopology.entries.forEach { topo ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = state.selectedTopology == topo,
                                onClick = { onUpdate(state.phyAMbps, state.phyBMbps, state.wifiEfficiencyPercent, state.fileSizeMB, topo) },
                                modifier = Modifier.testTag("calc_topo_${topo.name.lowercase()}")
                            )
                            Text(
                                text = topologyLabel(topo),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        // Result Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.calc_estimated_real), style = MaterialTheme.typography.titleMedium)
                        SmallTagBadge(stringResource(R.string.estimate_badge))
                    }
                    Text(
                        text = "${selected.estimatedRealMbps} Mbps",
                        style = MaterialTheme.typography.displaySmall,
                        fontFamily = MonoFontFamily,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "${selected.estimatedRealMBps} MB/s  •  ${selected.estimatedRealMiBps} MiB/s",
                        style = MaterialTheme.typography.labelLarge,
                        fontFamily = MonoFontFamily
                    )
                    HorizontalDivider()
                    KeyValueRow(
                        stringResource(R.string.calc_theoretical_combined),
                        "${selected.theoreticalCombinedMbps} Mbps",
                        monoValue = true
                    )
                    KeyValueRow(
                        stringResource(R.string.calc_estimated_time),
                        formatDurationSeconds(selected.estimatedTransferSeconds),
                        monoValue = true
                    )
                }
            }
        }

        // Visual Topology Comparison Bar Chart
        item {
            TopologyComparisonBarChart(
                estimates = result.comparisons,
                selected = state.selectedTopology
            )
        }

        // Estimated Transfer Times per Topology
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.calc_estimated_time), style = MaterialTheme.typography.titleSmall)
                    result.comparisons.forEach { est ->
                        val isSel = est.topology == state.selectedTopology
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = topologyShortLabel(est.topology),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.weight(0.55f)
                            )
                            Text(
                                text = "${est.estimatedRealMBps} MB/s • ${formatDurationSeconds(est.estimatedTransferSeconds)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFontFamily,
                                color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(0.45f)
                            )
                        }
                    }
                }
            }
        }

        // Optimization tips
        item {
            val tips = if (language == AppLanguage.PT_BR) result.recommendationsPt else result.recommendationsEn
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.wifi_tab_recommendations), style = MaterialTheme.typography.titleSmall)
                    tips.forEach { tip ->
                        Text("→ $tip", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

@Composable
private fun topologyLabel(topo: NetworkTopology): String = when (topo) {
    NetworkTopology.SAME_WIFI_CHANNEL -> stringResource(R.string.calc_topo_same_channel)
    NetworkTopology.INDEPENDENT_WIFI_BANDS -> stringResource(R.string.calc_topo_indep_bands)
    NetworkTopology.ONE_ETHERNET_ONE_WIFI -> stringResource(R.string.calc_topo_one_eth)
    NetworkTopology.BOTH_ETHERNET -> stringResource(R.string.calc_topo_both_eth)
}

@Composable
private fun topologyShortLabel(topo: NetworkTopology): String = when (topo) {
    NetworkTopology.SAME_WIFI_CHANNEL -> "Wi-Fi mesmo canal"
    NetworkTopology.INDEPENDENT_WIFI_BANDS -> "Wi-Fi bandas indep."
    NetworkTopology.ONE_ETHERNET_ONE_WIFI -> "1 Ethernet + 1 Wi-Fi"
    NetworkTopology.BOTH_ETHERNET -> "Ambos Ethernet"
}

private fun formatDurationSeconds(seconds: Double): String {
    if (!seconds.isFinite()) return "—"
    val totalSec = seconds.toLong()
    val min = totalSec / 60
    val remSec = seconds - (min * 60)
    return if (min > 0) "${min}m ${WifiChannelMath.roundOneDecimal(remSec)}s" else "${WifiChannelMath.roundOneDecimal(seconds)}s"
}
