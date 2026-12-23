package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusWeak
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.engine.WifiChannelMath
import com.example.domain.model.WifiBand
import com.example.domain.model.WifiNetwork
import com.example.ui.theme.SpectrumColors
import kotlin.math.abs

/**
 * Interactive Wi-Fi Channel Occupancy Graph (2.4 GHz, 5 GHz, 6 GHz).
 * Features real channel-width curves, overlap transparency, DFS shaded regions,
 * connected network highlight, zoom/pan, and direct tap-to-select network inspection.
 */
@Composable
fun ChannelSpectrumCanvas(
    band: WifiBand,
    networks: List<WifiNetwork>,
    selectedBssid: String?,
    onSelectNetwork: (WifiNetwork?) -> Unit,
    modifier: Modifier = Modifier
) {
    val (bandMinMhz, bandMaxMhz) = when (band) {
        WifiBand.BAND_2_4_GHZ -> 2400f to 2496f
        WifiBand.BAND_5_GHZ -> 5160f to 5885f
        WifiBand.BAND_6_GHZ -> 5935f to 7125f
        WifiBand.UNKNOWN -> 2400f to 2496f
    }

    var zoom by remember(band) { mutableFloatStateOf(1f) }
    var panFraction by remember(band) { mutableFloatStateOf(0f) } // 0f..1f of scrollable window

    val totalSpan = bandMaxMhz - bandMinMhz
    val visibleSpan = totalSpan / zoom
    val maxStart = (bandMaxMhz - visibleSpan).coerceAtLeast(bandMinMhz)
    val viewStartMhz = (bandMinMhz + (maxStart - bandMinMhz) * panFraction).coerceIn(bandMinMhz, maxStart)
    val viewEndMhz = viewStartMhz + visibleSpan

    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val axisLabelColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val connectedHighlightColor = MaterialTheme.colorScheme.primary
    val surfaceBg = MaterialTheme.colorScheme.surface

    val leftPadPx = 82f
    val rightPadPx = 20f
    val topPadPx = 28f
    val bottomPadPx = 56f

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = surfaceBg),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${band.label} (${viewStartMhz.toInt()}–${viewEndMhz.toInt()} MHz)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { zoom = (zoom / 1.4f).coerceAtLeast(1f) },
                        modifier = Modifier.testTag("chart_zoom_out")
                    ) {
                        Icon(Icons.Outlined.ZoomOut, contentDescription = "Zoom out", modifier = Modifier.size(20.dp))
                    }
                    IconButton(
                        onClick = {
                            zoom = 1f
                            panFraction = 0f
                        },
                        modifier = Modifier.testTag("chart_zoom_reset")
                    ) {
                        Icon(Icons.Outlined.CenterFocusWeak, contentDescription = "Reset zoom", modifier = Modifier.size(20.dp))
                    }
                    IconButton(
                        onClick = { zoom = (zoom * 1.4f).coerceAtMost(6f) },
                        modifier = Modifier.testTag("chart_zoom_in")
                    ) {
                        Icon(Icons.Outlined.ZoomIn, contentDescription = "Zoom in", modifier = Modifier.size(20.dp))
                    }
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .testTag("channel_spectrum_canvas")
                    .pointerInput(band, zoom) {
                        detectHorizontalDragGestures { _, dragAmount ->
                            if (zoom > 1.01f && size.width > 0) {
                                val deltaFraction = -dragAmount / (size.width * (zoom - 1f)).coerceAtLeast(1f)
                                panFraction = (panFraction + deltaFraction).coerceIn(0f, 1f)
                            }
                        }
                    }
                    .pointerInput(networks, viewStartMhz, viewEndMhz) {
                        detectTapGestures { offset ->
                            val chartW = (size.width - leftPadPx - rightPadPx).coerceAtLeast(1f)
                            val chartH = (size.height - topPadPx - bottomPadPx).coerceAtLeast(1f)
                            val tappedMhz = viewStartMhz + ((offset.x - leftPadPx) / chartW) * (viewEndMhz - viewStartMhz)
                            val tappedDbm = -20f - ((offset.y - topPadPx) / chartH) * 80f

                            // Find closest AP whose span covers tappedMhz and is nearest to tappedDbm
                            val bestMatch = networks
                                .filter { tappedMhz >= it.spanStartMhz - 4 && tappedMhz <= it.spanEndMhz + 4 }
                                .minByOrNull { ap ->
                                    val freqDist = abs(ap.centerFreqMhz - tappedMhz) * 0.6f
                                    val dbmDist = abs(ap.rssiDbm - tappedDbm)
                                    freqDist + dbmDist
                                }
                            onSelectNetwork(bestMatch)
                        }
                    }
            ) {
                val chartW = (size.width - leftPadPx - rightPadPx).coerceAtLeast(1f)
                val chartH = (size.height - topPadPx - bottomPadPx).coerceAtLeast(1f)

                fun mhzToX(mhz: Float): Float = leftPadPx + ((mhz - viewStartMhz) / (viewEndMhz - viewStartMhz)) * chartW
                fun dbmToY(dbm: Float): Float {
                    val norm = ((dbm + 100f) / 80f).coerceIn(0f, 1f) // -100 dBm bottom .. -20 dBm top
                    return topPadPx + chartH * (1f - norm)
                }

                // 1. Shade DFS zones on 5 GHz (Ch 52-64 -> 5250..5330 MHz, Ch 100-144 -> 5490..5730 MHz)
                if (band == WifiBand.BAND_5_GHZ) {
                    val dfsRanges = listOf(5250f to 5330f, 5490f to 5730f)
                    dfsRanges.forEach { (dStart, dEnd) ->
                        val x1 = mhzToX(dStart).coerceIn(leftPadPx, leftPadPx + chartW)
                        val x2 = mhzToX(dEnd).coerceIn(leftPadPx, leftPadPx + chartW)
                        if (x2 > x1) {
                            drawRect(
                                color = SpectrumColors.DfsZone.copy(alpha = 0.11f),
                                topLeft = Offset(x1, topPadPx),
                                size = Size(x2 - x1, chartH)
                            )
                        }
                    }
                }

                // 2. Horizontal dBm gridlines & labels
                val textPaint = android.graphics.Paint().apply {
                    color = axisLabelColor
                    textSize = 26f
                    isAntiAlias = true
                }
                listOf(-20, -40, -60, -80, -100).forEach { dbm ->
                    val y = dbmToY(dbm.toFloat())
                    drawLine(gridColor, Offset(leftPadPx, y), Offset(leftPadPx + chartW, y), strokeWidth = 1f)
                    drawContext.canvas.nativeCanvas.drawText("$dbm", 8f, y + 8f, textPaint)
                }

                // 3. Vertical channel ticks
                val tickChannels = when (band) {
                    WifiBand.BAND_2_4_GHZ -> listOf(1, 3, 6, 9, 11, 13)
                    WifiBand.BAND_5_GHZ -> listOf(36, 48, 52, 64, 100, 116, 132, 144, 149, 165)
                    WifiBand.BAND_6_GHZ -> listOf(5, 37, 69, 101, 133, 165, 197, 229)
                    WifiBand.UNKNOWN -> emptyList()
                }
                val chPaint = android.graphics.Paint().apply {
                    color = axisLabelColor
                    textSize = 24f
                    textAlign = android.graphics.Paint.Align.CENTER
                    isAntiAlias = true
                }
                tickChannels.forEach { ch ->
                    val freq = WifiChannelMath.channelToFrequency(band, ch).toFloat()
                    if (freq in viewStartMhz..viewEndMhz) {
                        val x = mhzToX(freq)
                        drawLine(gridColor.copy(alpha = 0.6f), Offset(x, topPadPx), Offset(x, topPadPx + chartH), strokeWidth = 1f)
                        drawContext.canvas.nativeCanvas.drawText("Ch $ch", x, topPadPx + chartH + 26f, chPaint)
                        drawContext.canvas.nativeCanvas.drawText("${freq.toInt()}", x, topPadPx + chartH + 48f, chPaint)
                    }
                }

                // 4. Draw each Wi-Fi network spectral curve
                val baseY = dbmToY(-100f)
                networks.forEachIndexed { idx, ap ->
                    val xStart = mhzToX(ap.spanStartMhz.toFloat())
                    val xEnd = mhzToX(ap.spanEndMhz.toFloat())
                    if (xEnd < leftPadPx || xStart > leftPadPx + chartW) return@forEachIndexed

                    val clampedStart = xStart.coerceIn(leftPadPx, leftPadPx + chartW)
                    val clampedEnd = xEnd.coerceIn(leftPadPx, leftPadPx + chartW)
                    val peakY = dbmToY(ap.rssiDbm.toFloat())
                    val spanPx = (clampedEnd - clampedStart).coerceAtLeast(8f)
                    val shoulder = spanPx * 0.18f

                    val baseColor = if (ap.isConnected) {
                        connectedHighlightColor
                    } else {
                        SpectrumColors.ChartPalette[idx % SpectrumColors.ChartPalette.size]
                    }
                    val isSelected = selectedBssid != null && ap.bssid.equals(selectedBssid, ignoreCase = true)

                    val curvePath = Path().apply {
                        moveTo(clampedStart, baseY)
                        cubicTo(
                            clampedStart + shoulder * 0.5f, peakY,
                            clampedStart + shoulder, peakY,
                            clampedStart + spanPx * 0.25f, peakY
                        )
                        lineTo(clampedEnd - spanPx * 0.25f, peakY)
                        cubicTo(
                            clampedEnd - shoulder, peakY,
                            clampedEnd - shoulder * 0.5f, peakY,
                            clampedEnd, baseY
                        )
                        close()
                    }

                    val fillAlpha = when {
                        isSelected -> 0.34f
                        ap.isConnected -> 0.28f
                        else -> 0.15f
                    }
                    drawPath(path = curvePath, color = baseColor.copy(alpha = fillAlpha), style = Fill)

                    val strokePath = Path().apply {
                        moveTo(clampedStart, baseY)
                        cubicTo(
                            clampedStart + shoulder * 0.5f, peakY,
                            clampedStart + shoulder, peakY,
                            clampedStart + spanPx * 0.25f, peakY
                        )
                        lineTo(clampedEnd - spanPx * 0.25f, peakY)
                        cubicTo(
                            clampedEnd - shoulder, peakY,
                            clampedEnd - shoulder * 0.5f, peakY,
                            clampedEnd, baseY
                        )
                    }
                    drawPath(
                        path = strokePath,
                        color = baseColor,
                        style = Stroke(width = if (isSelected || ap.isConnected) 5.5f else 2.8f, cap = StrokeCap.Round)
                    )

                    // Label SSID above peak for strongest/selected/connected APs
                    if (isSelected || ap.isConnected || idx < 6) {
                        val centerX = (clampedStart + clampedEnd) / 2f
                        val label = (if (ap.isHidden) "<oculta>" else ap.ssid).take(14)
                        val lblPaint = android.graphics.Paint().apply {
                            color = baseColor.toArgb()
                            textSize = if (isSelected || ap.isConnected) 26f else 22f
                            textAlign = android.graphics.Paint.Align.CENTER
                            isFakeBoldText = isSelected || ap.isConnected
                            isAntiAlias = true
                        }
                        drawContext.canvas.nativeCanvas.drawText(
                            label,
                            centerX.coerceIn(leftPadPx + 40f, leftPadPx + chartW - 40f),
                            (peakY - 8f).coerceAtLeast(22f),
                            lblPaint
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.graph_tap_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (band == WifiBand.BAND_5_GHZ) {
                Text(
                    text = stringResource(R.string.graph_dfs_legend),
                    style = MaterialTheme.typography.labelSmall,
                    color = SpectrumColors.DfsZone
                )
            }
        }
    }
}

/**
 * Multi-network temporal signal stability graph showing RSSI history over recent scans.
 */
@Composable
fun TemporalSignalStabilityChart(
    networks: List<WifiNetwork>,
    selectedBssid: String?,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val shown = remember(networks, selectedBssid) {
        val top = networks.filter { it.rssiHistory.isNotEmpty() }.take(6).toMutableList()
        if (selectedBssid != null && top.none { it.bssid.equals(selectedBssid, ignoreCase = true) }) {
            networks.firstOrNull { it.bssid.equals(selectedBssid, ignoreCase = true) }?.let { top.add(0, it) }
        }
        top
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.graph_temporal_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
            ) {
                val leftPad = 70f
                val chartW = (size.width - leftPad - 12f).coerceAtLeast(1f)
                val chartH = (size.height - 20f).coerceAtLeast(1f)
                val paint = android.graphics.Paint().apply {
                    color = labelColor
                    textSize = 24f
                    isAntiAlias = true
                }

                fun dbmToY(dbm: Int): Float {
                    val norm = ((dbm + 100f) / 70f).coerceIn(0f, 1f)
                    return 10f + chartH * (1f - norm)
                }

                listOf(-30, -55, -75, -95).forEach { dbm ->
                    val y = dbmToY(dbm)
                    drawLine(gridColor, Offset(leftPad, y), Offset(leftPad + chartW, y), strokeWidth = 1f)
                    drawContext.canvas.nativeCanvas.drawText("$dbm", 6f, y + 7f, paint)
                }

                shown.forEachIndexed { idx, ap ->
                    val color = SpectrumColors.ChartPalette[idx % SpectrumColors.ChartPalette.size]
                    val hist = ap.rssiHistory
                    if (hist.size == 1) {
                        drawCircle(color, 5f, Offset(leftPad + chartW, dbmToY(hist[0].rssiDbm)))
                    } else if (hist.size > 1) {
                        val path = Path()
                        val stepX = chartW / (hist.size - 1)
                        hist.forEachIndexed { i, sample ->
                            val x = leftPad + i * stepX
                            val y = dbmToY(sample.rssiDbm)
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        val strokeW = if (ap.bssid.equals(selectedBssid, ignoreCase = true) || ap.isConnected) 4.5f else 2.2f
                        drawPath(path, color = color, style = Stroke(width = strokeW, cap = StrokeCap.Round))
                    }
                }
            }
        }
    }
}
