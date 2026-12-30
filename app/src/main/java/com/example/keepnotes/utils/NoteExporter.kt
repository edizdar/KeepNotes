package com.example.keepnotes.utils

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import com.example.keepnotes.R
import com.example.keepnotes.model.Note
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object NoteExporter {

    private val hexColorRegex = Regex("^#[0-9A-Fa-f]{6}$")

    private fun formatDate(context: Context, timestamp: Long): String {
        val tag = if (LocaleManager.getLanguage(context) == LocaleManager.LANG_EN) "en" else "tr"
        val fmt = SimpleDateFormat("dd MMMM yyyy, HH:mm", Locale.forLanguageTag(tag))
        return fmt.format(Date(timestamp))
    }

    private fun formatDuration(ms: Long): String {
        val totalSecs = (ms / 1000L).coerceAtLeast(0L)
        return String.format(Locale.US, "%02d:%02d", totalSecs / 60L, totalSecs % 60L)
    }

    private fun safeName(context: Context, note: Note): String {
        val title = NoteTitleHelper.resolveDisplayTitle(context, note)
        return sanitizeFileStem(title)
    }

    internal fun sanitizeFileStem(name: String): String {
        val cleaned = name.replace(Regex("[^a-zA-Z0-9ğüşıöçĞÜŞİÖÇ _-]"), "_").trim()
        return cleaned.ifBlank { "not" }.take(40)
    }

    internal fun sanitizeFileName(fileName: String): String {
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0 && dot < fileName.length - 1) {
            val stem = sanitizeFileStem(fileName.substring(0, dot))
            val ext = fileName.substring(dot + 1).replace(Regex("[^a-zA-Z0-9]"), "")
            if (ext.isNotEmpty()) "$stem.$ext" else stem
        } else {
            sanitizeFileStem(fileName)
        }
    }

    internal fun safeColorHex(color: String?): String {
        return if (color != null && hexColorRegex.matches(color)) color else "#FFFFFF"
    }

    internal fun htmlEscape(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    internal fun xmlEscape(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun htmlToPlainText(html: String): String {
        return html
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<p[^>]*>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("</p>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<li[^>]*>", RegexOption.IGNORE_CASE), "• ")
            .replace(Regex("</li>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .trim()
    }

    internal fun buildPlainBody(context: Context, note: Note): String = buildString {
        if (note.isChecklist) {
            note.checklistItems.forEach { item ->
                val mark = if (item.isChecked) "[✓]" else "[ ]"
                appendLine("$mark ${item.text}")
            }
        } else {
            append(htmlToPlainText(note.content))
        }
        if (note.audioRecords.isNotEmpty()) {
            if (isNotEmpty()) {
                appendLine()
                appendLine()
            }
            appendLine("${context.getString(R.string.export_audio_section)}:")
            note.audioRecords.forEachIndexed { idx, audio ->
                val name = audio.fileName.ifBlank { "ses_${idx + 1}.m4a" }
                appendLine("• $name (${formatDuration(audio.durationMs)})")
            }
        }
    }.trimEnd()

    private fun buildHtmlBody(context: Context, note: Note): String = buildString {
        if (note.isChecklist) {
            append("<ul style=\"list-style:none;padding-left:0;\">")
            note.checklistItems.forEach { item ->
                val check = if (item.isChecked) "&#9745;" else "&#9744;"
                val style = if (item.isChecked) "text-decoration:line-through;color:#888;" else ""
                append("<li style=\"margin:6px 0;$style\">$check ${htmlEscape(item.text)}</li>")
            }
            append("</ul>")
        } else {
            val sanitizedContent = note.content.replace(
                Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE),
                ""
            )
            append(sanitizedContent)
        }
        if (note.audioRecords.isNotEmpty()) {
            append("<div style=\"margin-top:20px;padding-top:12px;border-top:1px solid #ddd;\">")
            append("<strong>${htmlEscape(context.getString(R.string.export_audio_section))}</strong><ul>")
            note.audioRecords.forEachIndexed { idx, audio ->
                val name = htmlEscape(audio.fileName.ifBlank { "ses_${idx + 1}.m4a" })
                append("<li>$name (${formatDuration(audio.durationMs)})</li>")
            }
            append("</ul></div>")
        }
    }

    // ── HTML ──────────────────────────────────────────────
    fun exportHtml(context: Context, note: Note): Uri {
        val date = formatDate(context, note.updatedAt)
        val bgColor = safeColorHex(note.color)
        val displayTitle = NoteTitleHelper.resolveDisplayTitle(context, note)
        val safeTitle = htmlEscape(displayTitle)
        val tabTitle = htmlEscape(displayTitle)
        val bodyHtml = buildHtmlBody(context, note)
        val langTag = if (LocaleManager.getLanguage(context) == LocaleManager.LANG_EN) "en" else "tr"
        val pinnedLabel = htmlEscape(context.getString(R.string.pinned_label))
        val createdBy = htmlEscape(context.getString(R.string.export_created_by))

        val html = """<!DOCTYPE html>
<html lang="$langTag">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>$tabTitle</title>
<style>
  body { font-family: 'Segoe UI', sans-serif; max-width: 780px; margin: 40px auto; padding: 0 24px; background: #f5f5f5; }
  .card { background: $bgColor; border-radius: 16px; padding: 40px; box-shadow: 0 4px 24px rgba(0,0,0,0.10); }
  h1 { font-size: 28px; margin: 0 0 8px; color: #1a1a1a; }
  .meta { font-size: 13px; color: #888; margin-bottom: 32px; }
  .content { font-size: 16px; line-height: 1.8; color: #333; }
  .content img { max-width: 100%; height: auto; border-radius: 8px; margin: 12px 0; }
  footer { text-align: center; margin-top: 32px; font-size: 12px; color: #aaa; }
</style>
</head>
<body>
<div class="card">
  <h1>$safeTitle</h1>
  <div class="meta">📅 $date${if (note.isPinned) " &nbsp;·&nbsp; 📌 $pinnedLabel" else ""}</div>
  <div class="content">$bodyHtml</div>
</div>
<footer>$createdBy</footer>
</body>
</html>"""

        return writeFile(context, "${safeName(context, note)}.html", html.toByteArray(Charsets.UTF_8))
    }

    // ── TXT ───────────────────────────────────────────────
    fun exportTxt(context: Context, note: Note): Uri {
        val date = formatDate(context, note.updatedAt)
        val displayTitle = NoteTitleHelper.resolveDisplayTitle(context, note)
        val plain = buildPlainBody(context, note)
        val txt = buildString {
            appendLine(displayTitle)
            appendLine("─".repeat(40))
            appendLine(context.getString(R.string.export_date_label, date))
            if (note.isPinned) appendLine("📌 ${context.getString(R.string.pinned_label)}")
            appendLine()
            append(plain)
            appendLine()
            appendLine()
            appendLine("─".repeat(40))
            appendLine(context.getString(R.string.export_created_by))
        }
        return writeFile(context, "${safeName(context, note)}.txt", txt.toByteArray(Charsets.UTF_8))
    }

    // ── PDF (çok sayfalı) ─────────────────────────────────
    fun exportPdf(context: Context, note: Note): Uri {
        val pageWidth = 595
        val pageHeight = 842
        val margin = 56f
        val maxWidth = pageWidth - margin * 2f
        val bottomLimit = 796f

        val bgPaint = Paint().apply {
            color = try { Color.parseColor(safeColorHex(note.color)) } catch (_: Exception) { Color.WHITE }
        }
        val titlePaint = Paint().apply {
            color = Color.parseColor("#1A1A1A")
            textSize = 20f
            isFakeBoldText = true
            isAntiAlias = true
        }
        val metaPaint = Paint().apply {
            color = Color.parseColor("#888888")
            textSize = 11f
            isAntiAlias = true
        }
        val linePaint = Paint().apply {
            color = Color.parseColor("#E0E0E0")
            strokeWidth = 1f
        }
        val bodyPaint = Paint().apply {
            color = Color.parseColor("#333333")
            textSize = 13f
            isAntiAlias = true
        }
        val footerPaint = Paint().apply {
            color = Color.parseColor("#BBBBBB")
            textSize = 10f
            isAntiAlias = true
        }

        val document = PdfDocument()
        var pageNumber = 1

        fun newPage(): PdfDocument.Page {
            val info = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            val p = document.startPage(info)
            p.canvas.drawRect(margin - 16f, margin - 16f, pageWidth - margin + 16f, pageHeight - margin + 16f, bgPaint)
            return p
        }

        fun finishWithFooter(p: PdfDocument.Page) {
            p.canvas.drawText("${context.getString(R.string.export_created_by)}  ·  $pageNumber", margin, 820f, footerPaint)
            document.finishPage(p)
        }

        var page = newPage()
        var canvas: Canvas = page.canvas
        var y = margin + 20f

        // Title (wrapped)
        val displayTitle = NoteTitleHelper.resolveDisplayTitle(context, note)
        val titleLines = wrapText(displayTitle, titlePaint, maxWidth)
        for (line in titleLines) {
            if (line.isEmpty()) continue
            if (y > bottomLimit) {
                finishWithFooter(page)
                pageNumber++
                page = newPage()
                canvas = page.canvas
                y = margin + 16f
            }
            canvas.drawText(line, margin, y, titlePaint)
            y += 26f
        }

        // Date
        val date = formatDate(context, note.updatedAt)
        canvas.drawText("📅 $date", margin, y, metaPaint)
        y += 20f

        // Divider
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 22f

        // Body (multi-page)
        val lines = wrapText(buildPlainBody(context, note), bodyPaint, maxWidth)
        for (line in lines) {
            if (y > bottomLimit) {
                finishWithFooter(page)
                pageNumber++
                page = newPage()
                canvas = page.canvas
                y = margin + 16f
            }
            canvas.drawText(line, margin, y, bodyPaint)
            y += 20f
        }

        finishWithFooter(page)

        val bytes = ByteArrayOutputStream().also { document.writeTo(it) }.toByteArray()
        document.close()

        return writeFile(context, "${safeName(context, note)}.pdf", bytes)
    }

    private fun breakLongWord(word: String, paint: Paint, maxWidth: Float): List<String> {
        val parts = mutableListOf<String>()
        var chunk = ""
        for (ch in word) {
            val test = chunk + ch
            if (chunk.isNotEmpty() && paint.measureText(test) > maxWidth) {
                parts.add(chunk)
                chunk = ch.toString()
            } else {
                chunk = test
            }
        }
        if (chunk.isNotEmpty()) parts.add(chunk)
        return parts
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val result = mutableListOf<String>()
        val paragraphs = text.split("\n")
        for ((index, paragraph) in paragraphs.withIndex()) {
            val words = paragraph.split(" ")
            var line = ""
            for (word in words) {
                val pieces = if (paint.measureText(word) > maxWidth) {
                    breakLongWord(word, paint, maxWidth)
                } else {
                    listOf(word)
                }
                for (piece in pieces) {
                    val test = if (line.isEmpty()) piece else "$line $piece"
                    if (paint.measureText(test) <= maxWidth) {
                        line = test
                    } else {
                        if (line.isNotEmpty()) result.add(line)
                        line = piece
                    }
                }
            }
            if (line.isNotEmpty()) result.add(line)
            if (index < paragraphs.lastIndex) result.add("")
        }
        return result
    }

    // ── DOCX ──────────────────────────────────────────────
    fun exportDocx(context: Context, note: Note): Uri {
        val date = formatDate(context, note.updatedAt)
        val displayTitle = NoteTitleHelper.resolveDisplayTitle(context, note)
        val plain = buildPlainBody(context, note)

        val contentXml = buildDocxContent(displayTitle, date, plain)
        val bytes = buildDocxZip(contentXml)

        return writeFile(context, "${safeName(context, note)}.docx", bytes)
    }

    private fun buildDocxContent(title: String, date: String, content: String): String {
        val paragraphs = content.split("\n").joinToString("") { line ->
            """<w:p><w:r><w:t xml:space="preserve">${xmlEscape(line)}</w:t></w:r></w:p>"""
        }
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:wpc="http://schemas.microsoft.com/office/word/2010/wordprocessingCanvas"
  xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
<w:body>
  <w:p>
    <w:pPr><w:pStyle w:val="Heading1"/></w:pPr>
    <w:r><w:t>${xmlEscape(title)}</w:t></w:r>
  </w:p>
  <w:p>
    <w:r>
      <w:rPr><w:color w:val="888888"/><w:sz w:val="20"/></w:rPr>
      <w:t>${xmlEscape(date)}</w:t>
    </w:r>
  </w:p>
  <w:p><w:r><w:t></w:t></w:r></w:p>
  $paragraphs
  <w:sectPr>
    <w:pgSz w:w="12240" w:h="15840"/>
    <w:pgMar w:top="1440" w:right="1440" w:bottom="1440" w:left="1440"/>
  </w:sectPr>
</w:body>
</w:document>"""
    }

    private fun buildDocxZip(documentXml: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun addEntry(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            addEntry("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>""")

            addEntry("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>""")

            addEntry("word/_rels/document.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
</Relationships>""")

            addEntry("word/document.xml", documentXml)
        }
        return out.toByteArray()
    }

    // ── FILE WRITE + URI ──────────────────────────────────
    private fun writeFile(context: Context, fileName: String, bytes: ByteArray): Uri {
        val dir = File(context.cacheDir, "exports").also { it.mkdirs() }
        val file = File(dir, sanitizeFileName(fileName))
        FileOutputStream(file).use { it.write(bytes) }
        return FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
    }

    // ── SHARE ─────────────────────────────────────────────
    fun shareFile(context: Context, uri: Uri, mimeType: String, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_chooser_title)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, context.getString(R.string.share_no_app), Toast.LENGTH_SHORT).show()
        }
    }

    // ── SAVE TO DOWNLOADS ─────────────────────────────────
    fun saveToDownloads(context: Context, uri: Uri, fileName: String): Boolean {
        val safeFileName = sanitizeFileName(fileName)
        var pendingUri: Uri? = null
        return try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val mimeType = when {
                    safeFileName.endsWith(".pdf", true) -> "application/pdf"
                    safeFileName.endsWith(".html", true) -> "text/html"
                    safeFileName.endsWith(".txt", true) -> "text/plain"
                    safeFileName.endsWith(".docx", true) -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                    else -> "*/*"
                }
                val values = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Downloads.DISPLAY_NAME, safeFileName)
                    put(android.provider.MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val collection = android.provider.MediaStore.Downloads.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val itemUri = resolver.insert(collection, values) ?: return false
                pendingUri = itemUri
                val inputStream = resolver.openInputStream(uri) ?: run {
                    resolver.delete(itemUri, null, null)
                    return false
                }
                val outputStream = resolver.openOutputStream(itemUri) ?: run {
                    inputStream.close()
                    resolver.delete(itemUri, null, null)
                    return false
                }
                inputStream.use { input ->
                    outputStream.use { output -> input.copyTo(output) }
                }
                values.clear()
                values.put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
            } else {
                @Suppress("DEPRECATION")
                val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                downloads.mkdirs()
                val dest = File(downloads, safeFileName)
                val inputStream = context.contentResolver.openInputStream(uri) ?: return false
                inputStream.use { input ->
                    FileOutputStream(dest).use { output -> input.copyTo(output) }
                }
            }
            true
        } catch (e: Exception) {
            pendingUri?.let {
                try { context.contentResolver.delete(it, null, null) } catch (_: Exception) {}
            }
            e.printStackTrace()
            false
        }
    }
}
