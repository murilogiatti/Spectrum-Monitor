package com.example.data.export

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import com.example.data.repository.SessionAnalytics
import com.example.domain.engine.OuiDatabase
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Exports monitoring session reports to CSV, JSON, and native PDF via Storage Access Framework (SAF).
 * Supports optional deterministic MAC/BSSID/Bluetooth address anonymization.
 */
object ReportExporter {

    private val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    fun buildCsv(analytics: SessionAnalytics, anonymizeMac: Boolean): String {
        val sb = StringBuilder()
        sb.appendLine("# Spectrum Monitor Report")
        sb.appendLine("# Session: ${escapeCsv(analytics.session.name)} | Tag: ${escapeCsv(analytics.session.environmentTag)}")
        sb.appendLine("# Start: ${formatTs(analytics.session.startTimeMs)} | MAC Anonymized: $anonymizeMac")
        sb.appendLine()
        sb.appendLine("Type,Identifier,Name_SSID,Manufacturer,Band_Tech,Samples,Min_RSSI_dBm,Max_RSSI_dBm,Avg_RSSI_dBm,Channels,Widths_MHz,First_Seen,Last_Seen")

        for (w in analytics.wifiSummaries) {
            val id = if (anonymizeMac) OuiDatabase.anonymizeAddress(w.bssid) else w.bssid
            sb.appendLine(
                listOf(
                    "Wi-Fi",
                    id,
                    w.ssid.ifBlank { "<hidden>" },
                    w.manufacturer ?: "Unknown",
                    w.band,
                    w.sampleCount.toString(),
                    w.minRssi.toString(),
                    w.maxRssi.toString(),
                    w.avgRssi.toString(),
                    w.channelsObserved.joinToString("|"),
                    w.widthsObserved.joinToString("|"),
                    formatTs(w.firstSeenMs),
                    formatTs(w.lastSeenMs)
                ).joinToString(",") { escapeCsv(it) }
            )
        }

        for (b in analytics.btSummaries) {
            val id = if (anonymizeMac) OuiDatabase.anonymizeAddress(b.address) else b.address
            sb.appendLine(
                listOf(
                    "Bluetooth",
                    id,
                    b.name ?: b.category,
                    b.manufacturer ?: "Unknown",
                    b.technology,
                    b.sampleCount.toString(),
                    b.minRssi?.toString() ?: "N/A",
                    b.maxRssi?.toString() ?: "N/A",
                    b.avgRssi?.toString() ?: "N/A",
                    "",
                    "",
                    formatTs(b.firstSeenMs),
                    formatTs(b.lastSeenMs)
                ).joinToString(",") { escapeCsv(it) }
            )
        }
        return sb.toString()
    }

    fun buildJson(analytics: SessionAnalytics, anonymizeMac: Boolean): String {
        val sb = StringBuilder()
        sb.appendLine("{")
        sb.appendLine("  \"app\": \"Spectrum Monitor\",")
        sb.appendLine("  \"macAnonymized\": $anonymizeMac,")
        sb.appendLine("  \"session\": {")
        sb.appendLine("    \"id\": ${analytics.session.id},")
        sb.appendLine("    \"name\": ${jsonStr(analytics.session.name)},")
        sb.appendLine("    \"environmentTag\": ${jsonStr(analytics.session.environmentTag)},")
        sb.appendLine("    \"startTime\": ${jsonStr(formatTs(analytics.session.startTimeMs))},")
        sb.appendLine("    \"endTime\": ${analytics.session.endTimeMs?.let { jsonStr(formatTs(it)) } ?: "null"},")
        sb.appendLine("    \"channelChangesCount\": ${analytics.channelChangesCount},")
        sb.appendLine("    \"widthChangesCount\": ${analytics.widthChangesCount}")
        sb.appendLine("  },")
        sb.appendLine("  \"wifiNetworks\": [")
        analytics.wifiSummaries.forEachIndexed { idx, w ->
            val id = if (anonymizeMac) OuiDatabase.anonymizeAddress(w.bssid) else w.bssid
            val comma = if (idx < analytics.wifiSummaries.lastIndex) "," else ""
            sb.appendLine("    {")
            sb.appendLine("      \"bssid\": ${jsonStr(id)},")
            sb.appendLine("      \"ssid\": ${jsonStr(w.ssid)},")
            sb.appendLine("      \"manufacturer\": ${w.manufacturer?.let { jsonStr(it) } ?: "null"},")
            sb.appendLine("      \"band\": ${jsonStr(w.band)},")
            sb.appendLine("      \"samples\": ${w.sampleCount},")
            sb.appendLine("      \"minRssiDbm\": ${w.minRssi},")
            sb.appendLine("      \"maxRssiDbm\": ${w.maxRssi},")
            sb.appendLine("      \"avgRssiDbm\": ${w.avgRssi},")
            sb.appendLine("      \"channels\": [${w.channelsObserved.joinToString(", ")}],")
            sb.appendLine("      \"widthsMhz\": [${w.widthsObserved.joinToString(", ")}],")
            sb.appendLine("      \"firstSeen\": ${jsonStr(formatTs(w.firstSeenMs))},")
            sb.appendLine("      \"lastSeen\": ${jsonStr(formatTs(w.lastSeenMs))}")
            sb.appendLine("    }$comma")
        }
        sb.appendLine("  ],")
        sb.appendLine("  \"bluetoothDevices\": [")
        analytics.btSummaries.forEachIndexed { idx, b ->
            val id = if (anonymizeMac) OuiDatabase.anonymizeAddress(b.address) else b.address
            val comma = if (idx < analytics.btSummaries.lastIndex) "," else ""
            sb.appendLine("    {")
            sb.appendLine("      \"address\": ${jsonStr(id)},")
            sb.appendLine("      \"isRandomizedAddress\": ${b.isRandomized},")
            sb.appendLine("      \"name\": ${b.name?.let { jsonStr(it) } ?: "null"},")
            sb.appendLine("      \"manufacturer\": ${b.manufacturer?.let { jsonStr(it) } ?: "null"},")
            sb.appendLine("      \"category\": ${jsonStr(b.category)},")
            sb.appendLine("      \"technology\": ${jsonStr(b.technology)},")
            sb.appendLine("      \"samples\": ${b.sampleCount},")
            sb.appendLine("      \"minRssiDbm\": ${b.minRssi ?: "null"},")
            sb.appendLine("      \"maxRssiDbm\": ${b.maxRssi ?: "null"},")
            sb.appendLine("      \"avgRssiDbm\": ${b.avgRssi ?: "null"},")
            sb.appendLine("      \"firstSeen\": ${jsonStr(formatTs(b.firstSeenMs))},")
            sb.appendLine("      \"lastSeen\": ${jsonStr(formatTs(b.lastSeenMs))}")
            sb.appendLine("    }$comma")
        }
        sb.appendLine("  ]")
        sb.append("}")
        return sb.toString()
    }

    private fun jsonStr(value: String): String {
        val escaped = value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
        return "\"$escaped\""
    }

    fun writePdf(outputStream: OutputStream, analytics: SessionAnalytics, anonymizeMac: Boolean) {
        val doc = PdfDocument()
        val pageWidth = 595 // A4 pt
        val pageHeight = 842
        var pageNumber = 1

        val titlePaint = Paint().apply {
            color = Color.rgb(15, 23, 42)
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val sectionPaint = Paint().apply {
            color = Color.rgb(0, 100, 138)
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint().apply {
            color = Color.rgb(30, 41, 59)
            textSize = 9.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val metaPaint = Paint().apply {
            color = Color.rgb(71, 85, 105)
            textSize = 10f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
        var page = doc.startPage(pageInfo)
        var canvas = page.canvas
        var y = 44f

        fun ensureSpace(needed: Float) {
            if (y + needed > pageHeight - 40f) {
                doc.finishPage(page)
                pageNumber++
                pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                page = doc.startPage(pageInfo)
                canvas = page.canvas
                y = 44f
            }
        }

        canvas.drawText("Spectrum Monitor — Relatório de Sessão", 36f, y, titlePaint)
        y += 22f
        canvas.drawText("Sessão: ${analytics.session.name} (${analytics.session.environmentTag})", 36f, y, metaPaint)
        y += 15f
        canvas.drawText("Início: ${formatTs(analytics.session.startTimeMs)} | MAC Anonimizado: $anonymizeMac", 36f, y, metaPaint)
        y += 15f
        canvas.drawText(
            "Wi-Fi detectados: ${analytics.wifiSummaries.size} | Bluetooth: ${analytics.btSummaries.size} | Trocas de canal: ${analytics.channelChangesCount} | Trocas de largura: ${analytics.widthChangesCount}",
            36f,
            y,
            metaPaint
        )
        y += 26f

        canvas.drawText("Redes Wi-Fi Observadas", 36f, y, sectionPaint)
        y += 16f
        for (w in analytics.wifiSummaries) {
            ensureSpace(28f)
            val id = if (anonymizeMac) OuiDatabase.anonymizeAddress(w.bssid) else w.bssid
            val ssidLabel = w.ssid.ifBlank { "<oculta>" }.take(22)
            val line1 = "$ssidLabel  [$id]  ${w.band}  Ch:${w.channelsObserved.joinToString("/")}"
            val line2 = "  RSSI min/med/max: ${w.minRssi}/${w.avgRssi}/${w.maxRssi} dBm | Width: ${w.widthsObserved.joinToString("/")} MHz | Fab: ${w.manufacturer ?: "N/D"}"
            canvas.drawText(line1, 36f, y, bodyPaint)
            y += 12f
            canvas.drawText(line2, 36f, y, bodyPaint)
            y += 15f
        }

        y += 12f
        ensureSpace(30f)
        canvas.drawText("Dispositivos Bluetooth Observados", 36f, y, sectionPaint)
        y += 16f
        for (b in analytics.btSummaries) {
            ensureSpace(28f)
            val id = if (anonymizeMac) OuiDatabase.anonymizeAddress(b.address) else b.address
            val label = (b.name ?: b.category).take(22)
            val line1 = "$label  [$id]  ${b.technology}  Cat:${b.category}"
            val line2 = "  RSSI min/med/max: ${b.minRssi ?: "-"}/${b.avgRssi ?: "-"}/${b.maxRssi ?: "-"} dBm | Fab: ${b.manufacturer ?: "N/D"} | Rand: ${b.isRandomized}"
            canvas.drawText(line1, 36f, y, bodyPaint)
            y += 12f
            canvas.drawText(line2, 36f, y, bodyPaint)
            y += 15f
        }

        doc.finishPage(page)
        try {
            doc.writeTo(outputStream)
        } finally {
            doc.close()
        }
    }

    fun exportToUri(
        context: Context,
        uri: Uri,
        format: ExportFormat,
        analytics: SessionAnalytics,
        anonymizeMac: Boolean
    ): Result<Unit> = runCatching {
        context.contentResolver.openOutputStream(uri)?.use { os ->
            when (format) {
                ExportFormat.CSV -> os.write(buildCsv(analytics, anonymizeMac).toByteArray(Charsets.UTF_8))
                ExportFormat.JSON -> os.write(buildJson(analytics, anonymizeMac).toByteArray(Charsets.UTF_8))
                ExportFormat.PDF -> writePdf(os, analytics, anonymizeMac)
            }
            os.flush()
        } ?: error("Não foi possível abrir o destino de exportação.")
    }

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(",") || value.contains("\"") || value.contains("\n")
        return if (needsQuotes) "\"${value.replace("\"", "\"\"")}\"" else value
    }

    private fun formatTs(ts: Long): String = dateFmt.format(Date(ts))
}

enum class ExportFormat(val mimeType: String, val extension: String) {
    CSV("text/csv", "csv"),
    JSON("application/json", "json"),
    PDF("application/pdf", "pdf")
}
