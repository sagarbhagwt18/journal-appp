package com.example.data

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ExportItem(
    val title: String,
    val subtitle: String,
    val contentHtml: String,
    val fontFamily: JournalFontFamily,
    val fontSizeSp: Int,
    val textAlign: JournalTextAlign,
    val attachments: List<Attachment>,
)

data class RestoredBackupResult(
    val foldersRestored: Int,
    val entriesRestored: Int,
    val notesRestored: Int,
    val mediaRestored: Int,
)

class ExportManager(
    private val context: Context,
    private val mediaStorage: MediaStorage,
) {

    // --- Real PDF Export via Android PdfDocument ---
    suspend fun exportToPdf(
        outputUri: Uri,
        documentTitle: String,
        items: List<ExportItem>,
    ): Result<Long> = withContext(Dispatchers.IO) {
        try {
            val pageWidth = 595 // A4 pt
            val pageHeight = 842
            val margin = 48f
            val contentWidth = (pageWidth - margin * 2).toInt()

            val pdf = PdfDocument()
            var pageNum = 1
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
            var canvas = page.canvas
            var y = margin

            fun newPage() {
                pdf.finishPage(page)
                pageNum++
                page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                y = margin
            }

            fun drawWrapped(text: CharSequence, paint: TextPaint, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL, extraGap: Float = 8f) {
                val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, contentWidth)
                    .setAlignment(align)
                    .setLineSpacing(4f, 1.18f)
                    .build()
                for (line in 0 until layout.lineCount) {
                    val lineTop = layout.getLineTop(line).toFloat()
                    val lineBottom = layout.getLineBottom(line).toFloat()
                    val lineHeight = lineBottom - lineTop
                    if (y + lineHeight > pageHeight - margin) {
                        newPage()
                    }
                    canvas.save()
                    canvas.translate(margin, y - lineTop)
                    canvas.clipRect(0f, lineTop, contentWidth.toFloat(), lineBottom)
                    layout.draw(canvas)
                    canvas.restore()
                    y += lineHeight
                }
                y += extraGap
            }

            val headerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.parseColor("#262421")
                textSize = 22f
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            }
            drawWrapped(documentTitle, headerPaint, extraGap = 18f)

            val dividerPaint = Paint().apply {
                color = AndroidColor.parseColor("#DDD7CC")
                strokeWidth = 1f
            }

            items.forEachIndexed { idx, item ->
                if (idx > 0) {
                    if (y > pageHeight - 160f) newPage()
                    y += 8f
                    canvas.drawLine(margin, y, pageWidth - margin, y, dividerPaint)
                    y += 18f
                }

                val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = AndroidColor.parseColor("#262421")
                    textSize = 15f
                    typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
                }
                val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = AndroidColor.parseColor("#8C5E4A")
                    textSize = 9.5f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                }
                drawWrapped(item.title.ifBlank { "Untitled" }, titlePaint, extraGap = 3f)
                drawWrapped(item.subtitle, metaPaint, extraGap = 10f)

                val rich = RichTextState.fromHtml(item.contentHtml)
                val spannable = SpannableString(rich.text.ifBlank { " " })
                for (span in rich.spans) {
                    val s = span.start.coerceIn(0, spannable.length)
                    val e = span.end.coerceIn(0, spannable.length)
                    if (s >= e) continue
                    val tfStyle = when {
                        span.style.bold && span.style.italic -> Typeface.BOLD_ITALIC
                        span.style.bold -> Typeface.BOLD
                        span.style.italic -> Typeface.ITALIC
                        else -> Typeface.NORMAL
                    }
                    if (tfStyle != Typeface.NORMAL) {
                        spannable.setSpan(StyleSpan(tfStyle), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    if (span.style.underline) {
                        spannable.setSpan(UnderlineSpan(), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    if (!span.style.colorHex.equals(EditorInkColor.CHARCOAL.hex, ignoreCase = true)) {
                        try {
                            spannable.setSpan(
                                ForegroundColorSpan(AndroidColor.parseColor(span.style.colorHex)),
                                s,
                                e,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                            )
                        } catch (_: Exception) {
                        }
                    }
                }
                val baseTypeface = when (item.fontFamily) {
                    JournalFontFamily.SERIF, JournalFontFamily.CLASSIC -> Typeface.SERIF
                    JournalFontFamily.MONO -> Typeface.MONOSPACE
                    JournalFontFamily.SANS -> Typeface.SANS_SERIF
                }
                val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = AndroidColor.parseColor("#262421")
                    textSize = (item.fontSizeSp * 0.72f).coerceIn(9.5f, 16f)
                    typeface = baseTypeface
                }
                val align = when (item.textAlign) {
                    JournalTextAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
                    JournalTextAlign.END -> Layout.Alignment.ALIGN_OPPOSITE
                    JournalTextAlign.START -> Layout.Alignment.ALIGN_NORMAL
                }
                drawWrapped(spannable, bodyPaint, align = align, extraGap = 10f)

                // Embed images that exist on disk
                for (att in item.attachments.filter { it.kind == AttachmentKind.IMAGE.name }) {
                    val f = File(att.localPath)
                    if (!f.exists()) continue
                    val bmp = BitmapFactory.decodeFile(f.absolutePath) ?: continue
                    val targetW = (contentWidth * att.widthFraction.toFloat().coerceIn(0.3f, 1f))
                    val targetH = targetW * (bmp.height.toFloat() / bmp.width.coerceAtLeast(1))
                    val clampedH = targetH.coerceAtMost(320f)
                    val clampedW = clampedH * (bmp.width.toFloat() / bmp.height.coerceAtLeast(1))
                    if (y + clampedH > pageHeight - margin) newPage()
                    val dest = Rect(margin.toInt(), y.toInt(), (margin + clampedW).toInt(), (y + clampedH).toInt())
                    canvas.drawBitmap(bmp, null, dest, null)
                    bmp.recycle()
                    y += clampedH + 10f
                }

                // List non-image attachments
                val files = item.attachments.filter { it.kind == AttachmentKind.FILE.name }
                if (files.isNotEmpty()) {
                    val attText = "Attachments: " + files.joinToString(", ") {
                        "${it.fileName} (${mediaStorage.formatFileSize(it.sizeBytes)})"
                    }
                    drawWrapped(attText, metaPaint, extraGap = 8f)
                }
            }

            pdf.finishPage(page)
            val baos = ByteArrayOutputStream()
            pdf.writeTo(baos)
            pdf.close()
            val bytes = baos.toByteArray()
            context.contentResolver.openOutputStream(outputUri)?.use { it.write(bytes) }
                ?: return@withContext Result.failure(IllegalStateException("Could not open output file."))
            Result.success(bytes.size.toLong())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- Real OpenXML DOCX Export ---
    suspend fun exportToDocx(
        outputUri: Uri,
        documentTitle: String,
        items: List<ExportItem>,
    ): Result<Long> = withContext(Dispatchers.IO) {
        try {
            val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""

            val rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

            val bodyXml = buildString {
                append(docxParagraph(documentTitle, bold = true, sizeHalfPt = 40, colorHex = "262421", fontName = "Georgia"))
                items.forEachIndexed { idx, item ->
                    if (idx > 0) append(docxParagraph("────────────────────────", colorHex = "DDD7CC", sizeHalfPt = 18))
                    append(docxParagraph(item.title.ifBlank { "Untitled" }, bold = true, sizeHalfPt = 30, colorHex = "262421", fontName = "Georgia"))
                    append(docxParagraph(item.subtitle, italic = true, sizeHalfPt = 19, colorHex = "8C5E4A", fontName = "Arial"))

                    val rich = RichTextState.fromHtml(item.contentHtml)
                    val alignXml = when (item.textAlign) {
                        JournalTextAlign.CENTER -> "center"
                        JournalTextAlign.END -> "right"
                        JournalTextAlign.START -> "left"
                    }
                    val fontName = when (item.fontFamily) {
                        JournalFontFamily.SERIF, JournalFontFamily.CLASSIC -> "Georgia"
                        JournalFontFamily.MONO -> "Courier New"
                        JournalFontFamily.SANS -> "Arial"
                    }
                    val sizeHalfPt = (item.fontSizeSp * 2).coerceIn(20, 48)
                    val lines = rich.text.split('\n')
                    var offset = 0
                    for (line in lines) {
                        val lineStart = offset
                        val lineEnd = offset + line.length
                        append("<w:p><w:pPr><w:jc w:val=\"$alignXml\"/></w:pPr>")
                        if (line.isEmpty()) {
                            append("<w:r><w:t xml:space=\"preserve\"> </w:t></w:r>")
                        } else {
                            var pos = lineStart
                            while (pos < lineEnd) {
                                val st = richStyleAt(rich, pos)
                                var next = pos + 1
                                while (next < lineEnd && richStyleAt(rich, next) == st) next++
                                val textChunk = xmlEscape(rich.text.substring(pos, next))
                                val hexColor = st.colorHex.removePrefix("#")
                                append("<w:r><w:rPr>")
                                append("<w:rFonts w:ascii=\"$fontName\" w:hAnsi=\"$fontName\"/>")
                                append("<w:sz w:val=\"$sizeHalfPt\"/>")
                                if (st.bold) append("<w:b/>")
                                if (st.italic) append("<w:i/>")
                                if (st.underline) append("<w:u w:val=\"single\"/>")
                                append("<w:color w:val=\"$hexColor\"/>")
                                append("</w:rPr><w:t xml:space=\"preserve\">$textChunk</w:t></w:r>")
                                pos = next
                            }
                        }
                        append("</w:p>")
                        offset = lineEnd + 1
                    }
                    if (item.attachments.isNotEmpty()) {
                        val names = item.attachments.joinToString(", ") { it.fileName }
                        append(docxParagraph("Attachments: $names", italic = true, sizeHalfPt = 18, colorHex = "6B665F"))
                    }
                }
            }

            val docXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>
    $bodyXml
    <w:sectPr/>
  </w:body>
</w:document>"""

            val baos = ByteArrayOutputStream()
            ZipOutputStream(baos).use { zip ->
                zip.putNextEntry(ZipEntry("[Content_Types].xml"))
                zip.write(contentTypes.toByteArray(Charsets.UTF_8))
                zip.closeEntry()

                zip.putNextEntry(ZipEntry("_rels/.rels"))
                zip.write(rels.toByteArray(Charsets.UTF_8))
                zip.closeEntry()

                zip.putNextEntry(ZipEntry("word/document.xml"))
                zip.write(docXml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            val bytes = baos.toByteArray()
            context.contentResolver.openOutputStream(outputUri)?.use { it.write(bytes) }
                ?: return@withContext Result.failure(IllegalStateException("Could not open output file."))
            Result.success(bytes.size.toLong())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- Real Full Backup ZIP (JSON metadata + all media files) ---
    suspend fun exportFullBackupZip(
        outputUri: Uri,
        profile: UserProfile?,
        folders: List<Folder>,
        entries: List<JournalEntry>,
        notes: List<Note>,
        attachments: List<Attachment>,
    ): Result<Long> = withContext(Dispatchers.IO) {
        try {
            val root = JSONObject().apply {
                put("version", 1)
                put("exportedAtMillis", System.currentTimeMillis())
                profile?.let {
                    put("preferences", JSONObject().apply {
                        put("themeMode", it.themeMode)
                        put("defaultFontFamily", it.defaultFontFamily)
                        put("defaultFontSizeSp", it.defaultFontSizeSp)
                        put("backupFrequency", it.backupFrequency)
                    })
                }
                put("folders", JSONArray().apply {
                    folders.forEach { f ->
                        put(JSONObject().apply {
                            put("id", f.id)
                            put("name", f.name)
                            put("defaultFolder", f.defaultFolder)
                            put("sortOrder", f.sortOrder)
                        })
                    }
                })
                put("entries", JSONArray().apply {
                    entries.forEach { e ->
                        put(JSONObject().apply {
                            put("id", e.id)
                            put("dateKey", e.dateKey)
                            put("title", e.title)
                            put("contentHtml", e.contentHtml)
                            put("plainTextPreview", e.plainTextPreview)
                            put("wordCount", e.wordCount)
                            put("fontFamily", e.fontFamily)
                            put("fontSizeSp", e.fontSizeSp)
                            put("textAlign", e.textAlign)
                            put("attachmentCount", e.attachmentCount)
                        })
                    }
                })
                put("notes", JSONArray().apply {
                    notes.forEach { n ->
                        put(JSONObject().apply {
                            put("id", n.id)
                            put("folderId", n.folderId)
                            put("title", n.title)
                            put("contentHtml", n.contentHtml)
                            put("plainTextPreview", n.plainTextPreview)
                            put("wordCount", n.wordCount)
                            put("pinned", n.pinned)
                            put("fontFamily", n.fontFamily)
                            put("fontSizeSp", n.fontSizeSp)
                            put("textAlign", n.textAlign)
                            put("attachmentCount", n.attachmentCount)
                        })
                    }
                })
                put("attachments", JSONArray().apply {
                    attachments.forEach { a ->
                        put(JSONObject().apply {
                            put("id", a.id)
                            put("ownerType", a.ownerType)
                            put("ownerId", a.ownerId)
                            put("kind", a.kind)
                            put("fileName", a.fileName)
                            put("mimeType", a.mimeType)
                            put("sizeBytes", a.sizeBytes)
                            put("widthFraction", a.widthFraction)
                            put("zipEntryName", "media/${a.id}_${a.fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")
                        })
                    }
                })
            }

            val baos = ByteArrayOutputStream()
            ZipOutputStream(baos).use { zip ->
                zip.putNextEntry(ZipEntry("journal_backup.json"))
                zip.write(root.toString(2).toByteArray(Charsets.UTF_8))
                zip.closeEntry()

                attachments.forEach { a ->
                    val file = File(a.localPath)
                    if (file.exists()) {
                        val zipName = "media/${a.id}_${a.fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"
                        zip.putNextEntry(ZipEntry(zipName))
                        file.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            }
            val bytes = baos.toByteArray()
            context.contentResolver.openOutputStream(outputUri)?.use { it.write(bytes) }
                ?: return@withContext Result.failure(IllegalStateException("Could not open backup destination."))
            Result.success(bytes.size.toLong())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- Real Restore from Backup ZIP ---
    suspend fun restoreFromBackupZip(
        userId: String,
        inputUri: Uri,
        repository: JournalRepository,
        existingFolderIds: Set<String>,
        existingEntryIds: Set<String>,
        existingNoteIds: Set<String>,
    ): Result<RestoredBackupResult> = withContext(Dispatchers.IO) {
        try {
            var jsonText: String? = null
            val mediaBytesMap = mutableMapOf<String, ByteArray>()

            context.contentResolver.openInputStream(inputUri)?.use { raw ->
                ZipInputStream(raw).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        val content = zip.readBytes()
                        if (entry.name == "journal_backup.json") {
                            jsonText = content.toString(Charsets.UTF_8)
                        } else if (entry.name.startsWith("media/")) {
                            mediaBytesMap[entry.name] = content
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
            } ?: return@withContext Result.failure(IllegalStateException("Unable to read backup archive."))

            val root = JSONObject(jsonText ?: return@withContext Result.failure(IllegalStateException("Invalid backup: missing journal_backup.json")))
            var foldersRestored = 0
            var entriesRestored = 0
            var notesRestored = 0
            var mediaRestored = 0

            val foldersArr = root.optJSONArray("folders") ?: JSONArray()
            for (i in 0 until foldersArr.length()) {
                val obj = foldersArr.getJSONObject(i)
                val id = obj.optString("id")
                if (id.isBlank() || id in existingFolderIds || obj.optBoolean("defaultFolder")) continue
                val res = repository.createFolder(id, obj.optString("name", "Folder"), obj.optInt("sortOrder", i + 1))
                if (res.isSuccess) foldersRestored++
            }

            val entriesArr = root.optJSONArray("entries") ?: JSONArray()
            for (i in 0 until entriesArr.length()) {
                val obj = entriesArr.getJSONObject(i)
                val id = obj.optString("id")
                if (id.isBlank() || id in existingEntryIds) continue
                val res = repository.createEntry(
                    entryId = id,
                    dateKey = obj.optString("dateKey", "2026-01-01"),
                    title = obj.optString("title", ""),
                    contentHtml = obj.optString("contentHtml", ""),
                    plainTextPreview = obj.optString("plainTextPreview", ""),
                    wordCount = obj.optInt("wordCount", 0),
                    fontFamily = JournalFontFamily.safeValueOf(obj.optString("fontFamily")),
                    fontSizeSp = obj.optInt("fontSizeSp", 16),
                    textAlign = JournalTextAlign.safeValueOf(obj.optString("textAlign")),
                    attachmentCount = obj.optInt("attachmentCount", 0),
                )
                if (res.isSuccess) entriesRestored++
            }

            val notesArr = root.optJSONArray("notes") ?: JSONArray()
            for (i in 0 until notesArr.length()) {
                val obj = notesArr.getJSONObject(i)
                val id = obj.optString("id")
                if (id.isBlank() || id in existingNoteIds) continue
                val res = repository.createNote(
                    noteId = id,
                    folderId = obj.optString("folderId", DEFAULT_NOTES_FOLDER_ID),
                    title = obj.optString("title", ""),
                    contentHtml = obj.optString("contentHtml", ""),
                    plainTextPreview = obj.optString("plainTextPreview", ""),
                    wordCount = obj.optInt("wordCount", 0),
                    pinned = obj.optBoolean("pinned", false),
                    fontFamily = JournalFontFamily.safeValueOf(obj.optString("fontFamily")),
                    fontSizeSp = obj.optInt("fontSizeSp", 16),
                    textAlign = JournalTextAlign.safeValueOf(obj.optString("textAlign")),
                    attachmentCount = obj.optInt("attachmentCount", 0),
                )
                if (res.isSuccess) notesRestored++
            }

            val attArr = root.optJSONArray("attachments") ?: JSONArray()
            for (i in 0 until attArr.length()) {
                val obj = attArr.getJSONObject(i)
                val id = obj.optString("id")
                val zipName = obj.optString("zipEntryName")
                val bytes = mediaBytesMap[zipName] ?: continue
                val fileName = obj.optString("fileName", "attachment")
                val localPath = mediaStorage.writeUserMediaFile(userId, "${id.take(6)}_$fileName", bytes)
                val res = repository.createAttachment(
                    attachmentId = id.ifBlank { generateDocId("att") },
                    ownerType = AttachmentOwnerType.safeValueOf(obj.optString("ownerType")),
                    ownerId = obj.optString("ownerId"),
                    kind = AttachmentKind.safeValueOf(obj.optString("kind")),
                    fileName = fileName,
                    mimeType = obj.optString("mimeType", "application/octet-stream"),
                    sizeBytes = bytes.size.toLong(),
                    localPath = localPath,
                    widthFraction = obj.optDouble("widthFraction", 1.0),
                )
                if (res.isSuccess) mediaRestored++
            }

            Result.success(
                RestoredBackupResult(foldersRestored, entriesRestored, notesRestored, mediaRestored)
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun richStyleAt(rich: RichTextState, pos: Int): InlineStyle {
        var result = InlineStyle()
        for (span in rich.spans) {
            if (pos >= span.start && pos < span.end) result = span.style
        }
        return result
    }

    private fun docxParagraph(
        text: String,
        bold: Boolean = false,
        italic: Boolean = false,
        sizeHalfPt: Int = 24,
        colorHex: String = "262421",
        fontName: String = "Arial",
    ): String = """<w:p><w:r><w:rPr><w:rFonts w:ascii="$fontName" w:hAnsi="$fontName"/>${if (bold) "<w:b/>" else ""}${if (italic) "<w:i/>" else ""}<w:sz w:val="$sizeHalfPt"/><w:color w:val="$colorHex"/></w:rPr><w:t xml:space="preserve">${xmlEscape(text)}</w:t></w:r></w:p>"""

    private fun xmlEscape(input: String): String = input
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
