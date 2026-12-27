package com.example.data

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.example.ui.theme.EditorInkBurgundy
import com.example.ui.theme.EditorInkCharcoal
import com.example.ui.theme.EditorInkEspresso
import com.example.ui.theme.EditorInkForest
import com.example.ui.theme.EditorInkSlateBlue
import com.example.ui.theme.EditorInkTerracotta
import java.util.UUID

enum class EditorInkColor(val label: String, val hex: String, val color: Color) {
    CHARCOAL("Charcoal", "#262421", EditorInkCharcoal),
    ESPRESSO("Espresso", "#5D4037", EditorInkEspresso),
    TERRACOTTA("Terracotta", "#8C5E4A", EditorInkTerracotta),
    FOREST("Forest", "#3B5A45", EditorInkForest),
    SLATE_BLUE("Slate Blue", "#3D5266", EditorInkSlateBlue),
    BURGUNDY("Burgundy", "#6E3540", EditorInkBurgundy);

    companion object {
        fun fromHex(hex: String?): EditorInkColor =
            entries.firstOrNull { it.hex.equals(hex, ignoreCase = true) } ?: CHARCOAL
    }
}

data class InlineStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val colorHex: String = EditorInkColor.CHARCOAL.hex,
)

data class RichSpan(
    val start: Int,
    val end: Int,
    val style: InlineStyle,
)

enum class ListType {
    NONE, BULLET, NUMBERED
}

/**
 * Lossless rich-text state storing plain text + inline formatting spans.
 * Serialized to clean semantic HTML for Firestore persistence and DOCX/PDF export.
 */
data class RichTextState(
    val text: String = "",
    val spans: List<RichSpan> = emptyList(),
) {
    fun wordCount(): Int {
        val cleaned = text
            .replace(Regex("(?m)^\\s*(?:•|\\d+\\.)\\s*"), "")
            .trim()
        if (cleaned.isEmpty()) return 0
        return cleaned.split(Regex("\\s+")).count { it.isNotBlank() }
    }

    fun plainTextPreview(maxLen: Int = 220): String {
        val singleLine = text.replace(Regex("\\s+"), " ").trim()
        return if (singleLine.length <= maxLen) singleLine else singleLine.take(maxLen - 1).trimEnd() + "…"
    }

    fun toggleBold(selStart: Int, selEnd: Int): RichTextState =
        toggleRangeStyle(selStart, selEnd, { it.bold }) { style, target -> style.copy(bold = target) }

    fun toggleItalic(selStart: Int, selEnd: Int): RichTextState =
        toggleRangeStyle(selStart, selEnd, { it.italic }) { style, target -> style.copy(italic = target) }

    fun toggleUnderline(selStart: Int, selEnd: Int): RichTextState =
        toggleRangeStyle(selStart, selEnd, { it.underline }) { style, target -> style.copy(underline = target) }

    fun applyColor(selStart: Int, selEnd: Int, hex: String): RichTextState {
        val s = minOf(selStart, selEnd).coerceIn(0, text.length)
        val e = maxOf(selStart, selEnd).coerceIn(0, text.length)
        if (s == e) return this
        val updated = applyStyleToRange(s, e) { it.copy(colorHex = hex) }
        return copy(spans = normalizeSpans(updated))
    }

    fun activeStyleAt(pos: Int): InlineStyle {
        if (text.isEmpty()) return InlineStyle()
        val index = (pos - 1).coerceIn(0, text.lastIndex)
        return styleAtChar(index)
    }

    fun onTextChanged(newText: String, changeCursorEnd: Int, typingStyle: InlineStyle): RichTextState {
        if (newText == text) return this
        val oldLen = text.length
        val newLen = newText.length
        val prefixLen = commonPrefixLength(text, newText)
        val suffixLen = commonSuffixLength(text, newText, prefixLen)
        val oldChangeEnd = oldLen - suffixLen
        val newChangeEnd = newLen - suffixLen
        val delta = newLen - oldLen

        val adjusted = mutableListOf<RichSpan>()
        for (span in spans) {
            when {
                span.end <= prefixLen -> adjusted.add(span)
                span.start >= oldChangeEnd -> {
                    val ns = (span.start + delta).coerceIn(0, newLen)
                    val ne = (span.end + delta).coerceIn(0, newLen)
                    if (ns < ne) adjusted.add(span.copy(start = ns, end = ne))
                }
                else -> {
                    if (span.start < prefixLen) {
                        adjusted.add(span.copy(start = span.start, end = prefixLen))
                    }
                    if (span.end > oldChangeEnd) {
                        val ns = (oldChangeEnd + delta).coerceIn(0, newLen)
                        val ne = (span.end + delta).coerceIn(0, newLen)
                        if (ns < ne) adjusted.add(span.copy(start = ns, end = ne))
                    }
                }
            }
        }
        // Apply active typing style to newly inserted characters
        if (newChangeEnd > prefixLen && typingStyle != InlineStyle()) {
            adjusted.add(RichSpan(prefixLen, newChangeEnd, typingStyle))
        }
        return RichTextState(text = newText, spans = normalizeSpans(adjusted, newLen))
    }

    fun toggleListOnCurrentLines(selStart: Int, selEnd: Int, type: ListType): Pair<RichTextState, Int> {
        val safeStart = minOf(selStart, selEnd).coerceIn(0, text.length)
        val safeEnd = maxOf(selStart, selEnd).coerceIn(0, text.length)
        val lineStart = text.lastIndexOf('\n', (safeStart - 1).coerceAtLeast(0)).let { if (it == -1) 0 else it + 1 }
        val lineEnd = text.indexOf('\n', safeEnd).let { if (it == -1) text.length else it }

        val block = text.substring(lineStart, lineEnd)
        val lines = block.split('\n')
        val bulletRegex = Regex("^•\\s*")
        val numberRegex = Regex("^\\d+\\.\\s*")

        val allBullet = lines.all { bulletRegex.containsMatchIn(it) }
        val allNumbered = lines.all { numberRegex.containsMatchIn(it) }

        val newLines = lines.mapIndexed { idx, line ->
            val stripped = line.replace(bulletRegex, "").replace(numberRegex, "")
            when (type) {
                ListType.BULLET -> if (allBullet) stripped else "• $stripped"
                ListType.NUMBERED -> if (allNumbered) stripped else "${idx + 1}. $stripped"
                ListType.NONE -> stripped
            }
        }
        val replacement = newLines.joinToString("\n")
        val updatedText = text.substring(0, lineStart) + replacement + text.substring(lineEnd)
        val updated = onTextChanged(updatedText, lineStart + replacement.length, InlineStyle())
        return updated to (lineStart + replacement.length)
    }

    fun toAnnotatedString(defaultInkColor: Color, isDarkTheme: Boolean): AnnotatedString {
        val builder = AnnotatedString.Builder(text)
        for (span in spans) {
            val s = span.start.coerceIn(0, text.length)
            val e = span.end.coerceIn(0, text.length)
            if (s >= e) continue
            val ink = if (span.style.colorHex.equals(EditorInkColor.CHARCOAL.hex, ignoreCase = true)) {
                defaultInkColor
            } else {
                val base = EditorInkColor.fromHex(span.style.colorHex).color
                if (isDarkTheme) lightenForDark(base) else base
            }
            val decorations = if (span.style.underline) TextDecoration.Underline else TextDecoration.None
            builder.addStyle(
                SpanStyle(
                    fontWeight = if (span.style.bold) FontWeight.Bold else null,
                    fontStyle = if (span.style.italic) FontStyle.Italic else null,
                    textDecoration = if (span.style.underline) decorations else null,
                    color = ink,
                ),
                start = s,
                end = e,
            )
        }
        return builder.toAnnotatedString()
    }

    private fun lightenForDark(color: Color): Color {
        return Color(
            red = (color.red + 0.35f).coerceAtMost(0.95f),
            green = (color.green + 0.35f).coerceAtMost(0.95f),
            blue = (color.blue + 0.35f).coerceAtMost(0.95f),
            alpha = 1f,
        )
    }

    private fun styleAtChar(index: Int): InlineStyle {
        var result = InlineStyle()
        for (span in spans) {
            if (index >= span.start && index < span.end) {
                result = span.style
            }
        }
        return result
    }

    private fun toggleRangeStyle(
        selStart: Int,
        selEnd: Int,
        getter: (InlineStyle) -> Boolean,
        setter: (InlineStyle, Boolean) -> InlineStyle,
    ): RichTextState {
        val s = minOf(selStart, selEnd).coerceIn(0, text.length)
        val e = maxOf(selStart, selEnd).coerceIn(0, text.length)
        if (s == e) return this
        val allHave = (s until e).all { getter(styleAtChar(it)) }
        val updated = applyStyleToRange(s, e) { setter(it, !allHave) }
        return copy(spans = normalizeSpans(updated))
    }

    private fun applyStyleToRange(
        s: Int,
        e: Int,
        transform: (InlineStyle) -> InlineStyle,
    ): List<RichSpan> {
        val boundaries = sortedSetOf(0, text.length, s, e)
        spans.forEach {
            boundaries.add(it.start.coerceIn(0, text.length))
            boundaries.add(it.end.coerceIn(0, text.length))
        }
        val pts = boundaries.toList()
        val result = mutableListOf<RichSpan>()
        for (i in 0 until pts.size - 1) {
            val a = pts[i]
            val b = pts[i + 1]
            if (a >= b) continue
            val current = styleAtChar(a)
            val next = if (a >= s && b <= e) transform(current) else current
            if (next != InlineStyle()) {
                result.add(RichSpan(a, b, next))
            }
        }
        return result
    }

    private fun normalizeSpans(raw: List<RichSpan>, maxLen: Int = text.length): List<RichSpan> {
        if (raw.isEmpty() || maxLen == 0) return emptyList()
        val sorted = raw
            .map { it.copy(start = it.start.coerceIn(0, maxLen), end = it.end.coerceIn(0, maxLen)) }
            .filter { it.start < it.end && it.style != InlineStyle() }
            .sortedWith(compareBy({ it.start }, { it.end }))
        val merged = mutableListOf<RichSpan>()
        for (span in sorted) {
            val last = merged.lastOrNull()
            if (last != null && last.style == span.style && span.start <= last.end) {
                merged[merged.lastIndex] = last.copy(end = maxOf(last.end, span.end))
            } else {
                merged.add(span)
            }
        }
        return merged
    }

    fun toHtml(): String {
        if (text.isEmpty()) return ""
        val sb = StringBuilder()
        val lines = text.split('\n')
        var offset = 0
        var inUl = false
        var inOl = false

        fun closeLists() {
            if (inUl) {
                sb.append("</ul>")
                inUl = false
            }
            if (inOl) {
                sb.append("</ol>")
                inOl = false
            }
        }

        val bulletPrefix = Regex("^•\\s*")
        val numberPrefix = Regex("^\\d+\\.\\s*")

        for (lineIdx in lines.indices) {
            val line = lines[lineIdx]
            val lineStart = offset
            val lineEnd = offset + line.length

            when {
                bulletPrefix.containsMatchIn(line) -> {
                    val m = bulletPrefix.find(line)!!.range.last + 1
                    if (inOl) { sb.append("</ol>"); inOl = false }
                    if (!inUl) { sb.append("<ul>"); inUl = true }
                    sb.append("<li>").append(renderSegmentHtml(lineStart + m, lineEnd)).append("</li>")
                }
                numberPrefix.containsMatchIn(line) -> {
                    val m = numberPrefix.find(line)!!.range.last + 1
                    if (inUl) { sb.append("</ul>"); inUl = false }
                    if (!inOl) { sb.append("<ol>"); inOl = true }
                    sb.append("<li>").append(renderSegmentHtml(lineStart + m, lineEnd)).append("</li>")
                }
                else -> {
                    closeLists()
                    sb.append("<p>").append(renderSegmentHtml(lineStart, lineEnd)).append("</p>")
                }
            }
            offset = lineEnd + 1
        }
        closeLists()
        return sb.toString()
    }

    private fun renderSegmentHtml(segStart: Int, segEnd: Int): String {
        if (segStart >= segEnd) return ""
        val sb = StringBuilder()
        var pos = segStart
        while (pos < segEnd) {
            val st = styleAtChar(pos)
            var next = pos + 1
            while (next < segEnd && styleAtChar(next) == st) next++
            val escaped = escapeHtml(text.substring(pos, next))
            var chunk = escaped
            if (st.colorHex != EditorInkColor.CHARCOAL.hex) {
                chunk = "<span style=\"color:${st.colorHex}\">$chunk</span>"
            }
            if (st.underline) chunk = "<u>$chunk</u>"
            if (st.italic) chunk = "<em>$chunk</em>"
            if (st.bold) chunk = "<strong>$chunk</strong>"
            sb.append(chunk)
            pos = next
        }
        return sb.toString()
    }

    companion object {
        fun fromHtml(html: String): RichTextState {
            if (html.isBlank()) return RichTextState()
            val textBuilder = StringBuilder()
            val spans = mutableListOf<RichSpan>()
            val stack = ArrayDeque<InlineStyle>()
            stack.addLast(InlineStyle())

            var i = 0
            var listCounter = 0
            var inOl = false
            var inUl = false
            var needsNewline = false

            fun ensureNewlineIfNeeded() {
                if (needsNewline && textBuilder.isNotEmpty()) {
                    textBuilder.append('\n')
                    needsNewline = false
                }
            }

            while (i < html.length) {
                if (html[i] == '<') {
                    val close = html.indexOf('>', i)
                    if (close == -1) {
                        textBuilder.append(html[i])
                        i++
                        continue
                    }
                    val tagRaw = html.substring(i + 1, close).trim()
                    val lower = tagRaw.lowercase()
                    when {
                        lower == "ul" -> { inUl = true; inOl = false }
                        lower == "/ul" -> { inUl = false; needsNewline = false }
                        lower == "ol" -> { inOl = true; inUl = false; listCounter = 0 }
                        lower == "/ol" -> { inOl = false; listCounter = 0; needsNewline = false }
                        lower == "p" || lower == "div" -> ensureNewlineIfNeeded()
                        lower == "/p" || lower == "/div" -> needsNewline = true
                        lower == "br" || lower == "br/" || lower == "br /" -> {
                            textBuilder.append('\n')
                            needsNewline = false
                        }
                        lower == "li" -> {
                            ensureNewlineIfNeeded()
                            if (inOl) {
                                listCounter++
                                textBuilder.append("$listCounter. ")
                            } else if (inUl) {
                                textBuilder.append("• ")
                            }
                        }
                        lower == "/li" -> needsNewline = true
                        lower == "b" || lower == "strong" -> {
                            stack.addLast(stack.last().copy(bold = true))
                        }
                        lower == "/b" || lower == "/strong" -> {
                            if (stack.size > 1) stack.removeLast()
                        }
                        lower == "i" || lower == "em" -> {
                            stack.addLast(stack.last().copy(italic = true))
                        }
                        lower == "/i" || lower == "/em" -> {
                            if (stack.size > 1) stack.removeLast()
                        }
                        lower == "u" -> {
                            stack.addLast(stack.last().copy(underline = true))
                        }
                        lower == "/u" -> {
                            if (stack.size > 1) stack.removeLast()
                        }
                        lower.startsWith("span") -> {
                            val colorMatch = Regex("color\\s*:\\s*(#[0-9a-fA-F]{6})").find(tagRaw)
                            val hex = colorMatch?.groupValues?.get(1)?.uppercase() ?: stack.last().colorHex
                            stack.addLast(stack.last().copy(colorHex = hex))
                        }
                        lower == "/span" -> {
                            if (stack.size > 1) stack.removeLast()
                        }
                    }
                    i = close + 1
                } else if (html[i] == '&') {
                    val semi = html.indexOf(';', i)
                    if (semi != -1 && semi - i <= 10) {
                        val entity = html.substring(i + 1, semi)
                        val decoded = when (entity) {
                            "amp" -> "&"
                            "lt" -> "<"
                            "gt" -> ">"
                            "quot" -> "\""
                            "apos", "#39" -> "'"
                            "nbsp" -> " "
                            else -> "&$entity;"
                        }
                        val st = stack.last()
                        val start = textBuilder.length
                        textBuilder.append(decoded)
                        if (st != InlineStyle()) spans.add(RichSpan(start, textBuilder.length, st))
                        i = semi + 1
                    } else {
                        val st = stack.last()
                        val start = textBuilder.length
                        textBuilder.append(html[i])
                        if (st != InlineStyle()) spans.add(RichSpan(start, textBuilder.length, st))
                        i++
                    }
                } else {
                    val st = stack.last()
                    val start = textBuilder.length
                    textBuilder.append(html[i])
                    if (st != InlineStyle()) spans.add(RichSpan(start, textBuilder.length, st))
                    i++
                }
            }
            val result = RichTextState(text = textBuilder.toString(), spans = spans)
            return result.copy(spans = result.normalizeSpans(spans, result.text.length))
        }

        private fun escapeHtml(input: String): String = buildString(input.length) {
            for (c in input) {
                when (c) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&#39;")
                    else -> append(c)
                }
            }
        }

        private fun commonPrefixLength(a: String, b: String): Int {
            val min = minOf(a.length, b.length)
            var i = 0
            while (i < min && a[i] == b[i]) i++
            return i
        }

        private fun commonSuffixLength(a: String, b: String, prefixLen: Int): Int {
            var i = 0
            val max = minOf(a.length - prefixLen, b.length - prefixLen)
            while (i < max && a[a.length - 1 - i] == b[b.length - 1 - i]) i++
            return i
        }
    }
}

fun generateDocId(prefix: String): String =
    "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}"
