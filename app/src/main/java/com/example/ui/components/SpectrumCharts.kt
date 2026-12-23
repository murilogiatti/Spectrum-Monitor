package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.BenchmarkResultEntity
import com.example.domain.engine.CellularBandMath
import com.example.domain.model.BluetoothDeviceInfo
import com.example.domain.model.BluetoothTech
import com.example.domain.model.CellTowerInfo
import com.example.domain.model.CellularRfSample
import com.example.domain.model.ChannelRecommendation
import com.example.domain.model.ConnectionQualityPoint
import com.example.domain.model.NetworkTopology
import com.example.domain.model.TopologyEstimate
import com.example.domain.model.WifiBand
import com.example.domain.model.WifiNetwork
import com.example.ui.theme.LocalSignalPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SpectrumColors

/**
 * Calibrated semicircular RF gauge for Cellular RSRP, RSRQ, or SINR.
 */
@Composable
fun RfArcGauge(
    label: String,
    valueText: String,
    normalized: Float,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val trackColor = MaterialTheme.colorScheme.outlineVariant
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Box(
            contentAlignment = Alignment.BottomCenter,
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .size(92.dp, 56.dp)
            ) {
                val strokeW = 10.dp.toPx()
                val arcSize = Size(size.width - strokeW, (size.width - strokeW))
                val topLeft = Offset(strokeW / 2f, strokeW / 2f)
                drawArc(
                    color = trackColor,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
                drawArc(
                    color = accentColor,
                    startAngle = 180f,
                    sweepAngle = 180f * normalized.coerceIn(0.03f, 1f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
            }
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelLarge,
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

/**
 * Live Cellular Multi-Metric RF History Chart (RSRP + RSRQ + SINR).
 */
@Composable
fun CellularRfHistoryChart(
    samples: List<CellularRfSample>,
    modifier: Modifier = Modifier
) {
    val palette = LocalSignalPalette.current
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val rsrpColor = SpectrumColors.Band24
    val rsrqColor = SpectrumColors.Band6
    val sinrColor = palette.excellent

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.mobile_history_chart_title),
                style = MaterialTheme.typography.titleSmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ChartLegendDot("RSRP", rsrpColor)
                ChartLegendDot("RSRQ", rsrqColor)
                ChartLegendDot("SINR", sinrColor)
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(145.dp)
            ) {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@Canvas

                listOf(0.15f, 0.5f, 0.85f).forEach { f ->
                    drawLine(gridColor, Offset(0f, h * f), Offset(w, h * f), strokeWidth = 1f)
                }

                fun drawNormalizedSeries(values: List<Float?>, color: Color) {
                    val indexed = values.mapIndexedNotNull { idx, v -> v?.let { idx to it } }
                    if (indexed.isEmpty()) return
                    if (indexed.size == 1) {
                        val y = h * (1f - indexed[0].second.coerceIn(0f, 1f))
                        drawCircle(color, 5f, Offset(w * 0.92f, y))
                        return
                    }
                    val path = Path()
                    val stepX = w / (values.size - 1).coerceAtLeast(1)
                    indexed.forEachIndexed { i, (idx, norm) ->
                        val x = idx * stepX
                        val y = h * (1f - norm.coerceIn(0.04f, 0.96f))
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, color = color, style = Stroke(width = 3.2f, cap = StrokeCap.Round))
                }

                drawNormalizedSeries(samples.map { it.rsrpDbm?.let { v -> CellularBandMath.rsrpToNormalized(v) } }, rsrpColor)
                drawNormalizedSeries(samples.map { it.rsrqDb?.let { v -> CellularBandMath.rsrqToNormalized(v) } }, rsrqColor)
                drawNormalizedSeries(samples.map { it.sinrDb?.let { v -> CellularBandMath.sinrToNormalized(v) } }, sinrColor)
            }
        }
    }
}

/**
 * Serving vs Neighboring Cell Tower RSRP comparison bar chart.
 */
@Composable
fun CellularTowersBarChart(
    servingCell: CellTowerInfo?,
    neighborCells: List<CellTowerInfo>,
    modifier: Modifier = Modifier
) {
    val cells = buildList {
        servingCell?.let { add(it) }
        addAll(neighborCells.take(7))
    }
    if (cells.isEmpty()) return

    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelArgb = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = SpectrumColors.Band5

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.mobile_cells_chart_title),
                style = MaterialTheme.typography.titleSmall
            )
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(165.dp)
            ) {
                val leftPad = 68f
                val bottomPad = 42f
                val topPad = 20f
                val chartW = (size.width - leftPad - 12f).coerceAtLeast(1f)
                val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

                val axisPaint = android.graphics.Paint().apply {
                    color = labelArgb
                    textSize = 23f
                    isAntiAlias = true
                }
                listOf(-60, -85, -110, -130).forEach { dbm ->
                    val norm = ((dbm + 130f) / 70f).coerceIn(0f, 1f)
                    val y = topPad + chartH * (1f - norm)
                    drawLine(gridColor, Offset(leftPad, y), Offset(leftPad + chartW, y), strokeWidth = 1f)
                    drawContext.canvas.nativeCanvas.drawText("$dbm", 4f, y + 7f, axisPaint)
                }

                val slotW = chartW / cells.size.coerceAtLeast(1)
                val barW = (slotW * 0.58f).coerceAtMost(58f)
                val lblPaint = android.graphics.Paint().apply {
                    color = labelArgb
                    textSize = 21f
                    textAlign = android.graphics.Paint.Align.CENTER
                    isAntiAlias = true
                }

                cells.forEachIndexed { idx, cell ->
                    val rsrp = cell.rsrpDbm ?: -130
                    val norm = CellularBandMath.rsrpToNormalized(rsrp).coerceAtLeast(0.06f)
                    val barH = chartH * norm
                    val cx = leftPad + slotW * idx + slotW / 2f
                    val topY = topPad + chartH - barH
                    val color = if (cell.isRegistered) primaryColor else secondaryColor.copy(alpha = 0.72f)

                    drawRoundRect(
                        color = color,
                        topLeft = Offset(cx - barW / 2f, topY),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(8f, 8f)
                    )
                    val tag = if (cell.isRegistered) "SRV" else (cell.pci?.let { "P$it" } ?: "#${idx + 1}")
                    drawContext.canvas.nativeCanvas.drawText(tag, cx, topPad + chartH + 20f, lblPaint)
                    cell.bandLabel?.let { b ->
                        drawContext.canvas.nativeCanvas.drawText(b.take(5), cx, topPad + chartH + 39f, lblPaint)
                    }
                }
            }
        }
    }
}

/**
 * Wi-Fi Channel Cleanliness Score Bar Chart (0..100) for the Recommendations tab.
 */
@Composable
fun ChannelScoreBarChart(
    recommendations: List<ChannelRecommendation>,
    modifier: Modifier = Modifier
) {
    if (recommendations.isEmpty()) return
    val ordered = recommendations.sortedBy { it.channel }.take(14)
    val palette = LocalSignalPalette.current
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelArgb = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.graph_channel_scores_title),
                style = MaterialTheme.typography.titleSmall
            )
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(155.dp)
            ) {
                val leftPad = 56f
                val bottomPad = 34f
                val topPad = 14f
                val chartW = (size.width - leftPad - 8f).coerceAtLeast(1f)
                val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

                val axisPaint = android.graphics.Paint().apply {
                    color = labelArgb
                    textSize = 22f
                    isAntiAlias = true
                }
                listOf(100, 75, 50, 25, 0).forEach { s ->
                    val y = topPad + chartH * (1f - s / 100f)
                    drawLine(gridColor, Offset(leftPad, y), Offset(leftPad + chartW, y), strokeWidth = 1f)
                    drawContext.canvas.nativeCanvas.drawText("$s", 4f, y + 6f, axisPaint)
                }

                val slotW = chartW / ordered.size
                val barW = (slotW * 0.62f).coerceAtMost(42f)
                val chPaint = android.graphics.Paint().apply {
                    color = labelArgb
                    textSize = 21f
                    textAlign = android.graphics.Paint.Align.CENTER
                    isAntiAlias = true
                }

                ordered.forEachIndexed { idx, rec ->
                    val barH = (chartH * (rec.score / 100f)).coerceAtLeast(6f)
                    val cx = leftPad + slotW * idx + slotW / 2f
                    val color = when {
                        rec.score >= 75 -> palette.excellent
                        rec.score >= 52 -> palette.good
                        rec.score >= 30 -> palette.fair
                        else -> palette.weak
                    }
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(cx - barW / 2f, topPad + chartH - barH),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                    drawContext.canvas.nativeCanvas.drawText("${rec.channel}", cx, topPad + chartH + 24f, chPaint)
                }
            }
        }
    }
}

/**
 * Stacked horizontal distribution chart for Overview: Wi-Fi bands & signal tiers.
 */
@Composable
fun WifiBandDistributionChart(
    networks: List<WifiNetwork>,
    modifier: Modifier = Modifier
) {
    val c24 = networks.count { it.band == WifiBand.BAND_2_4_GHZ }
    val c5 = networks.count { it.band == WifiBand.BAND_5_GHZ }
    val c6 = networks.count { it.band == WifiBand.BAND_6_GHZ }
    val total = (c24 + c5 + c6).coerceAtLeast(1)

    val strong = networks.count { it.rssiDbm >= -65 }
    val medium = networks.count { it.rssiDbm in -80..-66 }
    val weak = networks.count { it.rssiDbm < -80 }
    val sigTotal = (strong + medium + weak).coerceAtLeast(1)
    val palette = LocalSignalPalette.current

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.overview_band_chart_title), style = MaterialTheme.typography.titleMedium)

            StackedBarRow(
                segments = listOf(
                    (c24.toFloat() / total) to SpectrumColors.Band24,
                    (c5.toFloat() / total) to SpectrumColors.Band5,
                    (c6.toFloat() / total) to SpectrumColors.Band6
                ),
                hasData = networks.isNotEmpty()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ChartLegendDot("2,4 GHz ($c24)", SpectrumColors.Band24)
                ChartLegendDot("5 GHz ($c5)", SpectrumColors.Band5)
                ChartLegendDot("6 GHz ($c6)", SpectrumColors.Band6)
            }

            StackedBarRow(
                segments = listOf(
                    (strong.toFloat() / sigTotal) to palette.excellent,
                    (medium.toFloat() / sigTotal) to palette.fair,
                    (weak.toFloat() / sigTotal) to palette.weak
                ),
                hasData = networks.isNotEmpty()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ChartLegendDot("≥ -65 dBm ($strong)", palette.excellent)
                ChartLegendDot("-66..-80 ($medium)", palette.fair)
                ChartLegendDot("< -80 ($weak)", palette.weak)
            }
        }
    }
}

@Composable
private fun StackedBarRow(
    segments: List<Pair<Float, Color>>,
    hasData: Boolean
) {
    val emptyColor = MaterialTheme.colorScheme.surfaceVariant
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(14.dp)
            .clip(RoundedCornerShape(7.dp))
    ) {
        if (!hasData) {
            drawRect(emptyColor)
            return@Canvas
        }
        var x = 0f
        segments.forEach { (frac, color) ->
            val segW = size.width * frac.coerceIn(0f, 1f)
            if (segW > 0f) {
                drawRect(color = color, topLeft = Offset(x, 0f), size = Size(segW, size.height))
                x += segW
            }
        }
    }
}

/**
 * Bluetooth RSSI horizontal bar chart for strongest nearby devices.
 */
@Composable
fun BluetoothRssiBarChart(
    devices: List<BluetoothDeviceInfo>,
    modifier: Modifier = Modifier
) {
    val top = devices.filter { it.rssiDbm != null }.take(6)
    if (top.isEmpty()) return

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.bt_chart_title), style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChartLegendDot("BLE", SpectrumColors.BluetoothBle)
                    ChartLegendDot("Classic", SpectrumColors.BluetoothClassic)
                }
            }
            top.forEach { dev ->
                val rssi = dev.rssiDbm ?: -100
                val norm = ((rssi + 105f) / 65f).coerceIn(0.06f, 1f)
                val barColor = if (dev.technology == BluetoothTech.BLE) SpectrumColors.BluetoothBle else SpectrumColors.BluetoothClassic
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = (dev.name ?: dev.address).take(22),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$rssi dBm",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            color = barColor
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(norm)
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(barColor)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Dual-series live Wi-Fi Connection Telemetry chart: RSSI (dBm) & TX PHY (Mbps).
 */
@Composable
fun ConnectionDualTelemetryChart(
    history: List<ConnectionQualityPoint>,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val rssiColor = SpectrumColors.Band24
    val phyColor = SpectrumColors.Band5

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.diag_dual_chart_title), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ChartLegendDot("RSSI (dBm)", rssiColor)
                ChartLegendDot("PHY TX (Mbps)", phyColor)
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp)
            ) {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@Canvas

                listOf(0.2f, 0.5f, 0.8f).forEach { f ->
                    drawLine(gridColor, Offset(0f, h * f), Offset(w, h * f), strokeWidth = 1f)
                }
                if (history.isEmpty()) return@Canvas

                val maxPhy = (history.mapNotNull { it.txMbps }.maxOrNull() ?: 866).coerceAtLeast(100).toFloat()
                val stepX = w / (history.size - 1).coerceAtLeast(1)

                if (history.size == 1) {
                    val yRssi = h * (1f - ((history[0].rssiDbm + 100f) / 70f).coerceIn(0f, 1f))
                    drawCircle(rssiColor, 5f, Offset(w * 0.9f, yRssi))
                    history[0].txMbps?.let { phy ->
                        val yPhy = h * (1f - (phy / maxPhy).coerceIn(0f, 1f))
                        drawCircle(phyColor, 5f, Offset(w * 0.9f, yPhy))
                    }
                    return@Canvas
                }

                val rssiPath = Path()
                val phyPath = Path()
                var startedPhy = false
                history.forEachIndexed { idx, p ->
                    val x = idx * stepX
                    val yR = h * (1f - ((p.rssiDbm + 100f) / 70f).coerceIn(0.04f, 0.96f))
                    if (idx == 0) rssiPath.moveTo(x, yR) else rssiPath.lineTo(x, yR)

                    p.txMbps?.let { phy ->
                        val yP = h * (1f - (phy / maxPhy).coerceIn(0.04f, 0.96f))
                        if (!startedPhy) {
                            phyPath.moveTo(x, yP)
                            startedPhy = true
                        } else {
                            phyPath.lineTo(x, yP)
                        }
                    }
                }
                drawPath(rssiPath, color = rssiColor, style = Stroke(width = 3.2f, cap = StrokeCap.Round))
                if (startedPhy) {
                    drawPath(phyPath, color = phyColor, style = Stroke(width = 3.2f, cap = StrokeCap.Round))
                }
            }
        }
    }
}

/**
 * Saved LAN Benchmark Comparison Bar Chart (Upload vs Download Mbps across channel widths).
 */
@Composable
fun BenchmarkComparisonBarChart(
    benchmarks: List<BenchmarkResultEntity>,
    modifier: Modifier = Modifier
) {
    val shown = benchmarks.take(5)
    if (shown.isEmpty()) return
    val maxMbps = shown.maxOf { maxOf(it.uploadMbps ?: 0.0, it.downloadMbps ?: 0.0) }.coerceAtLeast(10.0)

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.bench_chart_title), style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChartLegendDot("UP", SpectrumColors.Band24)
                    ChartLegendDot("DOWN", SpectrumColors.Band5)
                }
            }
            shown.forEach { b ->
                val tag = "${b.channelWidthMhz?.let { "${it}MHz" } ?: "LAN"} • ${b.protocol.take(10)}"
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(tag, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    b.uploadMbps?.let { up ->
                        HorizontalMetricBar("UP ${up} Mbps", (up / maxMbps).toFloat(), SpectrumColors.Band24)
                    }
                    b.downloadMbps?.let { down ->
                        HorizontalMetricBar("DN ${down} Mbps", (down / maxMbps).toFloat(), SpectrumColors.Band5)
                    }
                }
            }
        }
    }
}

/**
 * Visual Topology Comparison Bar Chart for the Wi-Fi Performance Calculator.
 */
@Composable
fun TopologyComparisonBarChart(
    estimates: List<TopologyEstimate>,
    selected: NetworkTopology,
    modifier: Modifier = Modifier
) {
    val maxMbps = estimates.maxOfOrNull { it.estimatedRealMbps }?.coerceAtLeast(10.0) ?: 100.0
    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.secondary.copy(alpha = 0.72f)

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.calc_topology_comparison), style = MaterialTheme.typography.titleMedium)
            estimates.forEach { est ->
                val label = when (est.topology) {
                    NetworkTopology.SAME_WIFI_CHANNEL -> "Wi-Fi mesmo canal"
                    NetworkTopology.INDEPENDENT_WIFI_BANDS -> "Bandas Wi-Fi indep."
                    NetworkTopology.ONE_ETHERNET_ONE_WIFI -> "1 Ethernet + 1 Wi-Fi"
                    NetworkTopology.BOTH_ETHERNET -> "Ambos Ethernet"
                }
                val isSel = est.topology == selected
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSel) primary else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${est.estimatedRealMbps} Mbps",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSel) primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((est.estimatedRealMbps / maxMbps).toFloat().coerceIn(0.05f, 1f))
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(if (isSel) primary else muted)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HorizontalMetricBar(
    label: String,
    fraction: Float,
    color: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0.04f, 1f))
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(color)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = MonoFontFamily,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun ChartLegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
