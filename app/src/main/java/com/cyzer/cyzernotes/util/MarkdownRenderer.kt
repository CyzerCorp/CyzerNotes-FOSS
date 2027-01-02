package com.cyzer.cyzernotes.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import com.cyzer.cyzernotes.ui.theme.JetBrainsMonoFontFamily

/** Small, dependency-free Markdown renderer used by the plain-note preview. */
object MarkdownRenderer {
    private val fenceRegex = Regex("^\\s*(`{3,}|~{3,})")
    private val headingRegex = Regex("^\\s{0,3}(#{1,6})\\s+(.*?)(?:\\s+#+)?\\s*$")
    private val hrRegex = Regex("^\\s{0,3}(?:(?:\\*\\s*){3,}|(?:-\\s*){3,}|(?:_\\s*){3,})$")
    private val quoteRegex = Regex("^\\s{0,3}((?:>\\s?)+)(.*)$")
    private val listRegex = Regex("^(\\s*)([-*+]|\\d+[.)])\\s+(.*)$")
    private val taskRegex = Regex("^\\[([ xX])]\\s+(.*)$")
    private val linkPattern = Regex("\\[([^\\]]*)]\\(([^)]*)\\)")
    private val tableSeparatorRegex = Regex("^\\s*\\|?\\s*:?-{3,}:?\\s*(\\|\\s*:?-{3,}:?\\s*)+\\|?\\s*$")
    // Bare URLs: explicit scheme, www. host, or a domain with a 2+ letter TLD.
    // A single-letter TLD is rejected so abbreviations like "e.g" stay plain text.
    private val bareUrlRegex = Regex(
        "(?i)(?:https?://|www\\.)[^\\s<>\"'`]+" +
            "|(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,}(?:/[^\\s<>\"'`]*)?"
    )
    private val urlTrailingPunctuation = ".,;:!?\"'`"
    private val escapable = "\\`*_{}[]()#+-.!>~|:".toSet()
    private val quoteColor = Color(0xFF8A929A)
    private val codeBackground = Color(0x14FFFFFF)
    private val headingSizes = listOf(24.sp, 21.sp, 19.sp, 17.sp, 16.sp, 15.sp)

    fun render(text: String, codeColor: Color = Color(0xFF00CF6A)): AnnotatedString {
        return buildAnnotatedString {
            val lines = text.replace("\r\n", "\n").replace('\r', '\n').lines()
            var fenceChar: Char? = null
            var skipSeparator = false
            lines.forEachIndexed { index, raw ->
                if (skipSeparator) {
                    skipSeparator = false
                    return@forEachIndexed
                }
                val line = raw.trimEnd()
                val fenceMatch = fenceRegex.find(line)
                if (fenceChar != null) {
                    val closing = fenceMatch != null && fenceMatch.groupValues[1].first() == fenceChar
                    if (closing) {
                        fenceChar = null
                    } else {
                        withStyle(
                            SpanStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                color = codeColor,
                                background = codeBackground,
                            )
                        ) {
                            append(raw)
                        }
                    }
                    if (index < lines.lastIndex) append("\n")
                    return@forEachIndexed
                }
                if (fenceMatch != null) {
                    fenceChar = fenceMatch.groupValues[1].first()
                    if (index < lines.lastIndex) append("\n")
                    return@forEachIndexed
                }
                if (line.isBlank()) {
                    // Preserve the empty line without trimming it to nothing.
                } else if (hrRegex.matches(line)) {
                    withStyle(SpanStyle(color = quoteColor)) { append("────────────────────") }
                } else if (line.contains('|') && index + 1 < lines.size && tableSeparatorRegex.matches(lines[index + 1])) {
                    skipSeparator = true
                    appendTableRow(line, header = true, codeColor)
                } else if (line.contains('|')) {
                    appendTableRow(line, header = false, codeColor)
                } else {
                    val heading = headingRegex.find(line)
                    val quote = if (heading == null) quoteRegex.find(line) else null
                    val list = if (heading == null && quote == null) listRegex.find(line) else null
                    when {
                        heading != null -> {
                            val level = heading.groupValues[1].length
                            withStyle(
                                SpanStyle(
                                    fontSize = headingSizes[level - 1],
                                    fontWeight = FontWeight.Bold,
                                )
                            ) {
                                appendInline(heading.groupValues[2], codeColor)
                            }
                        }
                        quote != null -> {
                            val markers = quote.groupValues[1]
                            val depth = markers.count { it == '>' }
                            withStyle(SpanStyle(color = quoteColor, fontStyle = FontStyle.Italic)) {
                                repeat(depth) { append("│ ") }
                                appendInline(quote.groupValues[2], codeColor)
                            }
                        }
                        list != null -> {
                            val indent = list.groupValues[1]
                            val marker = list.groupValues[2]
                            val rest = list.groupValues[3]
                            val level = (indent.length / 2).coerceAtMost(6)
                            val prefixIndent = "  ".repeat(level)
                            if (marker.firstOrNull()?.isDigit() == true) {
                                val normalized = if (marker.endsWith(")")) marker.dropLast(1) + "." else marker
                                append(prefixIndent + normalized + " ")
                                appendInline(rest, codeColor)
                            } else {
                                val task = taskRegex.find(rest)
                                if (task != null) {
                                    val checked = task.groupValues[1].equals("x", ignoreCase = true)
                                    append(prefixIndent + if (checked) "☑ " else "☐ ")
                                    appendInline(task.groupValues[2], codeColor)
                                } else {
                                    val bullet = if (level == 0) "• " else "◦ "
                                    append(prefixIndent + bullet)
                                    appendInline(rest, codeColor)
                                }
                            }
                        }
                        else -> appendInline(line, codeColor)
                    }
                }
                if (index < lines.lastIndex) append("\n")
            }
        }
    }

    private fun AnnotatedString.Builder.appendTableRow(line: String, header: Boolean, codeColor: Color) {
        val cells = line.trim().trim('|').split('|').map { it.trim() }
        cells.forEachIndexed { i, cell ->
            if (i > 0) withStyle(SpanStyle(color = quoteColor)) { append(" │ ") }
            if (header) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { appendInline(cell, codeColor) }
            } else {
                appendInline(cell, codeColor)
            }
        }
    }

    private fun AnnotatedString.Builder.appendInline(text: String, codeColor: Color) {
        appendInlineRange(text, 0, text.length, codeColor)
    }

    private fun AnnotatedString.Builder.appendInlineRange(
        text: String,
        from: Int,
        to: Int,
        codeColor: Color,
    ) {
        var i = from
        while (i < to) {
            val c = text[i]
            if (c == '\\' && i + 1 < to && text[i + 1] in escapable) {
                append(text[i + 1])
                i += 2
                continue
            }
            if (c == '`') {
                val close = text.indexOf('`', i + 1)
                if (close in (i + 1) until to) {
                    val content = text.substring(i + 1, close)
                    withStyle(SpanStyle(fontFamily = JetBrainsMonoFontFamily, color = codeColor)) {
                        append(content)
                    }
                    i = close + 1
                    continue
                }
            }
            if (c == '[' || (c == '!' && i + 1 < to && text[i + 1] == '[')) {
                val bracketStart = if (c == '!') i + 1 else i
                val parsed = parseLink(text, bracketStart, to)
                if (parsed != null) {
                    val (labelStart, labelEnd, urlStart, urlEnd, after) = parsed
                    if (c == '!') {
                        withStyle(SpanStyle(color = codeColor, fontStyle = FontStyle.Italic)) {
                            appendInlineRange(text, labelStart, labelEnd, codeColor)
                        }
                    } else {
                        val url = text.substring(urlStart, urlEnd).trim()
                        withLinkStyle(url, codeColor) {
                            appendInlineRange(text, labelStart, labelEnd, codeColor)
                        }
                    }
                    i = after
                    continue
                }
            }
            if (c.isLetterOrDigit() && isUrlBoundary(text, i, from)) {
                val urlMatch = bareUrlRegex.matchAt(text, i)
                if (urlMatch != null) {
                    val end = trimUrlEnd(text, i, urlMatch.range.last + 1)
                    if (end > i) {
                        val raw = text.substring(i, end)
                        withLinkStyle(raw, codeColor) { append(raw) }
                        i = end
                        continue
                    }
                }
            }
            if (c == '~' && i + 1 < to && text[i + 1] == '~') {
                val close = findDelimiterClose(text, i + 2, to, '~', 2)
                if (close >= 0 && close > i + 2 && !text[close - 1].isWhitespace()) {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                        appendInlineRange(text, i + 2, close, codeColor)
                    }
                    i = close + 2
                    continue
                }
            }
            if (c == '*' || c == '_') {
                val run = countRun(text, i, to, c)
                val len = when {
                    c == '_' -> if (run >= 2) 2 else 1
                    run >= 3 -> 3
                    run == 2 -> 2
                    else -> 1
                }
                val openAllowed = c == '*' || (i == from || !text[i - 1].isLetterOrDigit())
                val afterOpen = i + len
                if (openAllowed && afterOpen < to && !text[afterOpen].isWhitespace()) {
                    val close = findDelimiterClose(text, afterOpen, to, c, len)
                    if (close > afterOpen && !text[close - 1].isWhitespace()) {
                        val style = when (len) {
                            3 -> SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)
                            2 -> SpanStyle(fontWeight = FontWeight.Bold)
                            else -> SpanStyle(fontStyle = FontStyle.Italic)
                        }
                        withStyle(style) {
                            appendInlineRange(text, afterOpen, close, codeColor)
                        }
                        i = close + len
                        continue
                    }
                }
            }
            append(c)
            i++
        }
    }

    private fun countRun(text: String, from: Int, to: Int, ch: Char): Int {
        var i = from
        while (i < to && text[i] == ch) i++
        return i - from
    }

    /**
     * Finds the closing delimiter run for [len]. Extra markers in the closing run stay
     * inside the inner range so nested styles like `**bold *italic***` resolve.
     */
    private fun findDelimiterClose(
        text: String,
        from: Int,
        to: Int,
        ch: Char,
        len: Int,
    ): Int {
        var j = from
        while (j < to) {
            val c = text[j]
            if (c == '\\' && j + 1 < to) {
                j += 2
                continue
            }
            if (c == '`') {
                val close = text.indexOf('`', j + 1)
                if (close in (j + 1) until to) {
                    j = close + 1
                    continue
                }
            }
            if (c != ch) {
                j++
                continue
            }
            val run = countRun(text, j, to, ch)
            if (ch == '_' && j + run < to && text[j + run].isLetterOrDigit()) {
                j += run
                continue
            }
            when {
                len == 1 && run % 2 == 1 -> return j + run - 1
                len == 1 -> Unit
                len == 2 && run >= 2 -> return j + run - 2
                len == 3 && run >= 3 -> return j + run - 3
            }
            if (len == 1 && run == 1) return j
            j += run
        }
        return -1
    }

    private data class ParsedLink(
        val labelStart: Int,
        val labelEnd: Int,
        val urlStart: Int,
        val urlEnd: Int,
        val after: Int,
    )

    private fun AnnotatedString.Builder.withLinkStyle(
        url: String,
        color: Color,
        block: AnnotatedString.Builder.() -> Unit,
    ) {
        val style = SpanStyle(color = color, textDecoration = TextDecoration.Underline)
        val target = normalizeUrl(url)
        withStyle(style) {
            if (target == null) {
                block()
            } else {
                withLink(LinkAnnotation.Url(target, TextLinkStyles(style = style)), block)
            }
        }
    }

    /** Returns an openable URL, adding https:// when the text is a bare host. */
    private fun normalizeUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    /** A URL may start after whitespace or opening punctuation, never mid-word or mid-email. */
    private fun isUrlBoundary(text: String, index: Int, from: Int): Boolean {
        if (index <= from) return true
        val prev = text[index - 1]
        return !(prev.isLetterOrDigit() || prev == '@' || prev == '.' || prev == '_' || prev == '/' || prev == '-')
    }

    /** Drops sentence punctuation and unmatched closing brackets from the URL end. */
    private fun trimUrlEnd(text: String, start: Int, end: Int): Int {
        var e = end
        while (e > start) {
            val last = text[e - 1]
            if (last in urlTrailingPunctuation) {
                e--
                continue
            }
            val open = when (last) {
                ')' -> '('
                ']' -> '['
                '}' -> '{'
                else -> null
            }
            if (open != null) {
                val segment = text.substring(start, e)
                if (segment.count { it == last } > segment.count { it == open }) {
                    e--
                    continue
                }
            }
            break
        }
        return e
    }

    private fun parseLink(text: String, bracketStart: Int, to: Int): ParsedLink? {
        if (bracketStart >= to || text[bracketStart] != '[') return null
        var i = bracketStart + 1
        var depth = 1
        while (i < to) {
            val c = text[i]
            if (c == '\\') {
                i += 2
                continue
            }
            if (c == '[') depth++
            if (c == ']') {
                depth--
                if (depth == 0) break
            }
            i++
        }
        if (i >= to || text[i] != ']') return null
        val labelEnd = i
        var j = i + 1
        if (j >= to || text[j] != '(') return null
        j++
        var parenDepth = 1
        while (j < to) {
            val c = text[j]
            if (c == '\\') {
                j += 2
                continue
            }
            if (c == '(') parenDepth++
            if (c == ')') {
                parenDepth--
                if (parenDepth == 0) break
            }
            j++
        }
        if (j >= to || text[j] != ')') return null
        return ParsedLink(bracketStart + 1, labelEnd, labelEnd + 2, j, j + 1)
    }

    /** Kept for callers that just want clickable-looking link labels stripped. */
    fun plainText(text: String): String = linkPattern.replace(text.removePrefix("!"), "$1")
}
