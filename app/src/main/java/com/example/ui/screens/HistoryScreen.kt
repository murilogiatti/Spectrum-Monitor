package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FiberManualRecord
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.MonitoringSessionEntity
import com.example.data.export.ExportFormat
import com.example.data.repository.SessionAnalytics
import com.example.domain.engine.OuiDatabase
import com.example.ui.components.DisclaimerBanner
import com.example.ui.components.KeyValueRow
import com.example.ui.components.SmallTagBadge
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    sessions: List<MonitoringSessionEntity>,
    activeSessionId: Long?,
    activeElapsedSec: Long,
    selectedAnalytics: SessionAnalytics?,
    comparisonPair: Pair<SessionAnalytics, SessionAnalytics>?,
    anonymizeMac: Boolean,
    exportFeedback: String?,
    onStartSession: (String, String, Int, Boolean) -> Unit,
    onStopSession: () -> Unit,
    onCaptureSnapshot: () -> Unit,
    onOpenSession: (MonitoringSessionEntity) -> Unit,
    onCloseSession: () -> Unit,
    onCompareSessions: (MonitoringSessionEntity, MonitoringSessionEntity) -> Unit,
    onCloseComparison: () -> Unit,
    onExportSession: (SessionAnalytics, ExportFormat) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onEraseAllData: () -> Unit,
    onToggleAnonymizeMac: (Boolean) -> Unit,
    onDismissFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    var sessionName by remember { mutableStateOf("") }
    var environmentTag by remember { mutableStateOf("Escritório / Sala") }
    var durationMin by remember { mutableIntStateOf(15) }
    var enableBackground by remember { mutableStateOf(false) }
    var showEraseConfirm by remember { mutableStateOf(false) }
    var compareSelection by remember { mutableStateOf<List<Long>>(emptyList()) }

    val fmt = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("history_screen"),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (exportFeedback != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(exportFeedback, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = onDismissFeedback) { Text(stringResource(R.string.close)) }
                    }
                }
            }
        }

        // Active or New Session Composer Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    width = if (activeSessionId != null) 1.5.dp else 1.dp,
                    color = if (activeSessionId != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (activeSessionId != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(
                                    Icons.Outlined.FiberManualRecord,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(stringResource(R.string.hist_active_session), style = MaterialTheme.typography.titleMedium)
                            }
                            SmallTagBadge("${activeElapsedSec / 60}m ${activeElapsedSec % 60}s")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onStopSession,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("hist_stop_session_btn")
                            ) {
                                Icon(Icons.Outlined.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(stringResource(R.string.hist_stop_session), modifier = Modifier.padding(start = 6.dp))
                            }
                            OutlinedButton(onClick = onCaptureSnapshot) {
                                Text("Snapshot")
                            }
                        }
                    } else {
                        Text(stringResource(R.string.hist_new_session), style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = sessionName,
                            onValueChange = { sessionName = it },
                            label = { Text(stringResource(R.string.hist_session_name)) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("hist_session_name_input")
                        )
                        OutlinedTextField(
                            value = environmentTag,
                            onValueChange = { environmentTag = it },
                            label = { Text("Ambiente / Tag") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Column {
                            Text("${stringResource(R.string.hist_duration_min)}: $durationMin min", style = MaterialTheme.typography.labelMedium)
                            Slider(
                                value = durationMin.toFloat(),
                                onValueChange = { durationMin = it.toInt() },
                                valueRange = 1f..120f
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.hist_bg_mode),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = enableBackground,
                                onCheckedChange = { enableBackground = it }
                            )
                        }
                        Button(
                            onClick = {
                                onStartSession(
                                    sessionName.ifBlank { "Sessão ${fmt.format(Date())}" },
                                    environmentTag,
                                    durationMin,
                                    enableBackground
                                )
                                sessionName = ""
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("hist_start_session_btn")
                        ) {
                            Text(stringResource(R.string.hist_start_session))
                        }
                    }
                }
            }
        }

        // Privacy MAC Anonymization + Compare + Erase All bar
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
                        Text(
                            text = stringResource(R.string.hist_anonymize_mac),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(checked = anonymizeMac, onCheckedChange = onToggleAnonymizeMac)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (compareSelection.size == 2) {
                                    val first = sessions.firstOrNull { it.id == compareSelection[0] }
                                    val second = sessions.firstOrNull { it.id == compareSelection[1] }
                                    if (first != null && second != null) {
                                        onCompareSessions(first, second)
                                    }
                                }
                            },
                            enabled = compareSelection.size == 2,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("hist_compare_btn")
                        ) {
                            Icon(Icons.Outlined.CompareArrows, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(
                                text = "${stringResource(R.string.hist_compare_sessions)} (${compareSelection.size}/2)",
                                modifier = Modifier.padding(start = 4.dp),
                                maxLines = 1
                            )
                        }
                        OutlinedButton(
                            onClick = { showEraseConfirm = true },
                            enabled = sessions.isNotEmpty(),
                            modifier = Modifier.testTag("hist_clear_all_btn")
                        ) {
                            Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(stringResource(R.string.hist_clear_all), modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                }
            }
        }

        if (sessions.isEmpty()) {
            item {
                DisclaimerBanner(text = stringResource(R.string.hist_empty))
            }
        } else {
            items(sessions, key = { it.id }) { session ->
                val checked = session.id in compareSelection
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenSession(session) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                compareSelection = if (isChecked) {
                                    (compareSelection + session.id).takeLast(2)
                                } else {
                                    compareSelection - session.id
                                }
                            }
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(session.name, style = MaterialTheme.typography.titleSmall)
                                SmallTagBadge(session.environmentTag)
                            }
                            Text(
                                text = fmt.format(Date(session.startTimeMs)) + " • ${session.configuredDurationMin} min",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onDeleteSession(session.id) }) {
                            Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.delete), modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }

    if (showEraseConfirm) {
        AlertDialog(
            onDismissRequest = { showEraseConfirm = false },
            title = { Text(stringResource(R.string.hist_clear_all)) },
            text = { Text(stringResource(R.string.hist_clear_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showEraseConfirm = false
                        compareSelection = emptyList()
                        onEraseAllData()
                    }
                ) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showEraseConfirm = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    selectedAnalytics?.let { analytics ->
        ModalBottomSheet(onDismissRequest = onCloseSession) {
            SessionDetailSheet(
                analytics = analytics,
                anonymizeMac = anonymizeMac,
                onExport = { fmtType -> onExportSession(analytics, fmtType) }
            )
        }
    }

    comparisonPair?.let { (first, second) ->
        ModalBottomSheet(onDismissRequest = onCloseComparison) {
            SessionComparisonSheet(first = first, second = second)
        }
    }
}

@Composable
private fun SessionDetailSheet(
    analytics: SessionAnalytics,
    anonymizeMac: Boolean,
    onExport: (ExportFormat) -> Unit
) {
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(analytics.session.name, style = MaterialTheme.typography.titleLarge)
            Text(
                text = "Wi-Fi: ${analytics.wifiSummaries.size} • Bluetooth: ${analytics.btSummaries.size} • Mudanças de canal: ${analytics.channelChangesCount} • Mudanças de largura: ${analytics.widthChangesCount}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Export buttons (CSV / JSON / PDF)
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onExport(ExportFormat.CSV) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("CSV", modifier = Modifier.padding(start = 4.dp))
                }
                OutlinedButton(onClick = { onExport(ExportFormat.JSON) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("JSON", modifier = Modifier.padding(start = 4.dp))
                }
                OutlinedButton(onClick = { onExport(ExportFormat.PDF) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("PDF", modifier = Modifier.padding(start = 4.dp))
                }
            }
        }

        item {
            DisclaimerBanner(text = stringResource(R.string.hist_range_events_note))
        }

        // Wi-Fi summaries
        item {
            Text("Wi-Fi (${analytics.wifiSummaries.size})", style = MaterialTheme.typography.titleSmall)
        }
        items(analytics.wifiSummaries.take(25)) { w ->
            val id = if (anonymizeMac) OuiDatabase.anonymizeAddress(w.bssid) else w.bssid
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${w.ssid.ifBlank { "<oculta>" }} • $id", style = MaterialTheme.typography.labelMedium)
                    Text(
                        "Min/Méd/Máx: ${w.minRssi}/${w.avgRssi}/${w.maxRssi} dBm • Canais: ${w.channelsObserved.joinToString("/")} • Larguras: ${w.widthsObserved.joinToString("/")} MHz",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Bluetooth summaries
        item {
            Text("Bluetooth (${analytics.btSummaries.size})", style = MaterialTheme.typography.titleSmall)
        }
        items(analytics.btSummaries.take(25)) { b ->
            val id = if (anonymizeMac) OuiDatabase.anonymizeAddress(b.address) else b.address
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${b.name ?: b.category} • $id (${b.technology})", style = MaterialTheme.typography.labelMedium)
                    Text(
                        "Min/Méd/Máx: ${b.minRssi ?: "-"}/${b.avgRssi ?: "-"}/${b.maxRssi ?: "-"} dBm • Amostras: ${b.sampleCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Reception range entry/exit log
        if (analytics.rangeEvents.isNotEmpty()) {
            item {
                HorizontalDivider()
                Text("Eventos de alcance de recepção", style = MaterialTheme.typography.titleSmall)
            }
            items(analytics.rangeEvents.take(20)) { ev ->
                val stateStr = if (ev.enteredRange) "Entrou no alcance" else "Saiu do alcance"
                val id = if (anonymizeMac) OuiDatabase.anonymizeAddress(ev.identifier) else ev.identifier
                Text(
                    text = "${timeFmt.format(Date(ev.timestampMs))} • [${ev.radioType}] ${ev.label} ($id) — $stateStr",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SessionComparisonSheet(
    first: SessionAnalytics,
    second: SessionAnalytics
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(stringResource(R.string.hist_compare_sessions), style = MaterialTheme.typography.titleLarge)
        HorizontalDivider()
        KeyValueRow("Sessão A", "${first.session.name} (${first.session.environmentTag})")
        KeyValueRow("Sessão B", "${second.session.name} (${second.session.environmentTag})")
        HorizontalDivider()
        KeyValueRow("Redes Wi-Fi (A vs B)", "${first.wifiSummaries.size} vs ${second.wifiSummaries.size}", monoValue = true)
        KeyValueRow("Dispositivos BT (A vs B)", "${first.btSummaries.size} vs ${second.btSummaries.size}", monoValue = true)
        KeyValueRow(
            "RSSI médio Wi-Fi (A vs B)",
            "${first.wifiSummaries.map { it.avgRssi }.takeIf { it.isNotEmpty() }?.average()?.toInt() ?: "-"} dBm vs ${second.wifiSummaries.map { it.avgRssi }.takeIf { it.isNotEmpty() }?.average()?.toInt() ?: "-"} dBm",
            monoValue = true
        )
        KeyValueRow(
            "Mudanças de canal (A vs B)",
            "${first.channelChangesCount} vs ${second.channelChangesCount}",
            monoValue = true
        )
        KeyValueRow(
            "Mudanças de largura (A vs B)",
            "${first.widthChangesCount} vs ${second.widthChangesCount}",
            monoValue = true
        )
    }
}
