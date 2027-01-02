package com.cyzer.cyzernotes.util

import java.text.DateFormat
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Date
import java.util.Locale

/** A text edit and the selection to apply after it. */
data class TextEdit(
    val text: String,
    val selectionStart: Int,
    val selectionEnd: Int = selectionStart,
)

enum class BlockStyle { HEADING, BULLET, NUMBERED, CHECKLIST, QUOTE }

object PlainTextTools {
    private val headingPrefix = Regex("^(#{1,6})\\s+")
    private val quotePrefix = Regex("^((?:>)\\s?)+")
    private val taskPrefix = Regex("^([-*+])\\s+\\[([ xX])]\\s+")
    private val bulletPrefix = Regex("^([-*+])\\s+")
    private val numberedPrefix = Regex("^(\\d+)([.)])\\s+")
    private val linkPattern = Regex("\\[([^\\]]*)]\\(([^)]*)\\)")

    private data class PrefixMatch(
        val style: BlockStyle,
        val start: Int,
        val end: Int,
    )

    private fun parsePrefix(line: String): PrefixMatch? {
        val indentLen = line.indexOfFirst { it != ' ' && it != '\t' }.let { if (it < 0) line.length else it }
        val rest = line.substring(indentLen)
        if (rest.isEmpty()) return null
        headingPrefix.find(rest)?.let { return PrefixMatch(BlockStyle.HEADING, indentLen, indentLen + it.value.length) }
        quotePrefix.find(rest)?.let { return PrefixMatch(BlockStyle.QUOTE, indentLen, indentLen + it.value.length) }
        taskPrefix.find(rest)?.let { return PrefixMatch(BlockStyle.CHECKLIST, indentLen, indentLen + it.value.length) }
        bulletPrefix.find(rest)?.let { return PrefixMatch(BlockStyle.BULLET, indentLen, indentLen + it.value.length) }
        numberedPrefix.find(rest)?.let { return PrefixMatch(BlockStyle.NUMBERED, indentLen, indentLen + it.value.length) }
        return null
    }

    private fun isValidOuterMarker(text: String, start: Int, end: Int, marker: String): Boolean {
        if (marker != "*") return true
        // A single `*` inside `**bold**` belongs to the bold marker, not italic.
        val beforeDouble = start > 0 && text[start - 1] == '*'
        val afterDouble = end < text.length && text[end] == '*'
        return !beforeDouble && !afterDouble
    }

    fun isWrapped(text: String, start: Int, end: Int, before: String, after: String = before): Boolean {
        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(s, text.length)
        val selected = text.substring(s, e)
        if (selected.isNotEmpty() &&
            selected.length >= before.length + after.length &&
            selected.startsWith(before) &&
            selected.endsWith(after) &&
            isValidOuterMarker(selected, 0, selected.length, before) &&
            !(before == "*" && selected.length > 2 && selected.startsWith("**") && selected.endsWith("**"))
        ) return true
        val bStart = s - before.length
        val aEnd = e + after.length
        return bStart >= 0 &&
            aEnd <= text.length &&
            text.regionMatches(bStart, before, 0, before.length) &&
            text.regionMatches(e, after, 0, after.length) &&
            isValidOuterMarker(text, bStart, aEnd, before)
    }

    fun wrap(text: String, start: Int, end: Int, before: String, after: String = before): TextEdit {
        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(s, text.length)
        val selected = text.substring(s, e)
        val inserted = before + selected + after
        val next = text.substring(0, s) + inserted + text.substring(e)
        return if (selected.isEmpty()) {
            TextEdit(next, s + before.length)
        } else {
            TextEdit(next, s + before.length, s + before.length + selected.length)
        }
    }

    /**
     * Adds markers around the selection, or removes them when the selection is already
     * wrapped (either selecting the inner text or the whole marked span).
     */
    fun toggleWrap(text: String, start: Int, end: Int, before: String, after: String = before): TextEdit {
        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(s, text.length)
        val selected = text.substring(s, e)
        val bLen = before.length
        val aLen = after.length

        // Selection includes the markers themselves.
        if (selected.length >= bLen + aLen &&
            selected.startsWith(before) &&
            selected.endsWith(after) &&
            isValidOuterMarker(selected, 0, selected.length, before) &&
            !(before == "*" && selected.length > 2 && selected.startsWith("**") && selected.endsWith("**"))
        ) {
            val inner = selected.substring(bLen, selected.length - aLen)
            val next = text.substring(0, s) + inner + text.substring(e)
            return TextEdit(next, s, s + inner.length)
        }

        // Markers sit immediately outside the selection (or around an empty cursor).
        if (isWrapped(text, s, e, before, after)) {
            val bStart = s - bLen
            val aEnd = e + aLen
            val next = text.substring(0, bStart) + selected + text.substring(aEnd)
            return TextEdit(next, bStart, bStart + selected.length)
        }

        return wrap(text, s, e, before, after)
    }

    fun detectBlockStyle(text: String, start: Int, end: Int): BlockStyle? {
        val (from, to) = selectionLineRange(text, start, end)
        val lines = text.substring(from, to).split("\n").filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null
        val styles = lines.map { parsePrefix(it)?.style ?: return null }
        val first = styles.first()
        return if (styles.all { it == first }) first else null
    }

    private fun selectionLineRange(text: String, start: Int, end: Int): Pair<Int, Int> {
        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(s, text.length)
        val from = if (s == 0) 0 else text.lastIndexOf('\n', s - 1).let { if (it < 0) 0 else it + 1 }
        val endProbe = if (e > s && e > 0 && text[e - 1] == '\n') e - 1 else e
        val to = text.indexOf('\n', endProbe).let { if (it < 0) text.length else it }
        return from to to
    }

    private data class LineMapping(
        val oldStart: Int,
        val oldLen: Int,
        val oldPrefixLen: Int,
        val newStart: Int,
        val newLen: Int,
        val newPrefixLen: Int,
    )

    /**
     * Converts the selected block of lines to [style], or removes that style when every
     * selected line already uses it. Blank lines inside a mixed block stay blank. The
     * selection is mapped over the prefix edits so it never selects the whole block
     * after the action.
     */
    fun toggleBlock(text: String, start: Int, end: Int, style: BlockStyle): TextEdit {
        val (blockStart, blockEnd) = selectionLineRange(text, start, end)
        val block = text.substring(blockStart, blockEnd)
        val lines = block.split("\n")
        val hasContent = lines.any { it.isNotEmpty() }
        val allTarget = hasContent && lines.filter { it.isNotEmpty() }.all { parsePrefix(it)?.style == style }

        var number = 1
        val mappings = mutableListOf<LineMapping>()
        val built = StringBuilder()
        var oldCursor = 0
        lines.forEachIndexed { index, line ->
            val oldStart = oldCursor
            val newStart = built.length
            val prefix = parsePrefix(line)
            val indentEnd = line.indexOfFirst { it != ' ' && it != '\t' }.let { if (it < 0) line.length else it }
            val oldPrefixEnd = prefix?.end ?: indentEnd
            val content = line.substring(oldPrefixEnd)
            val apply = hasContent.not() || line.isNotEmpty()

            var newPrefixText = ""
            if (apply) {
                newPrefixText = if (allTarget) {
                    ""
                } else {
                    when (style) {
                        BlockStyle.HEADING -> "## "
                        BlockStyle.BULLET -> "- "
                        BlockStyle.NUMBERED -> "${number}. "
                        BlockStyle.CHECKLIST -> "- [ ] "
                        BlockStyle.QUOTE -> "> "
                    }
                }
            }
            val indent = line.substring(0, indentEnd)
            val newLine = indent + newPrefixText + content
            if (apply && style == BlockStyle.NUMBERED && !allTarget) number++

            built.append(newLine)
            mappings += LineMapping(
                oldStart = oldStart,
                oldLen = line.length,
                oldPrefixLen = oldPrefixEnd,
                newStart = newStart,
                newLen = newLine.length,
                newPrefixLen = indent.length + newPrefixText.length,
            )
            oldCursor += line.length + 1
            if (index < lines.size - 1) built.append("\n")
        }

        val newBlock = built.toString()
        fun mapOffset(offset: Int): Int {
            if (offset < blockStart) return offset
            if (offset > blockEnd) return blockStart + newBlock.length + (offset - blockEnd)
            val rel = offset - blockStart
            for (m in mappings) {
                if (rel <= m.oldStart + m.oldLen) {
                    val local = (rel - m.oldStart).coerceIn(0, m.oldLen)
                    val contentOffset = if (local <= m.oldPrefixLen) 0 else local - m.oldPrefixLen
                    val newLocal = (m.newPrefixLen + contentOffset).coerceIn(0, m.newLen)
                    return blockStart + m.newStart + newLocal
                }
            }
            return blockStart + newBlock.length
        }

        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(s, text.length)
        val next = text.substring(0, blockStart) + newBlock + text.substring(blockEnd)
        val newStart = if (s == e) mapOffset(s) else mapOffset(s)
        val newEnd = if (s == e) newStart else mapOffset(e)
        return TextEdit(next, newStart, newEnd)
    }

    fun prefixLines(
        text: String,
        start: Int,
        end: Int,
        prefix: String,
        numbered: Boolean = false,
    ): TextEdit {
        val style = when {
            numbered -> BlockStyle.NUMBERED
            prefix.startsWith("#") -> BlockStyle.HEADING
            prefix.contains("[") -> BlockStyle.CHECKLIST
            prefix.startsWith(">") -> BlockStyle.QUOTE
            prefix.startsWith("-") || prefix.startsWith("*") || prefix.startsWith("+") -> BlockStyle.BULLET
            else -> null
        }
        if (style != null) return toggleBlock(text, start, end, style)
        // Arbitrary prefix fallback: toggle on all lines.
        val (from, to) = selectionLineRange(text, start, end)
        val block = text.substring(from, to)
        val lines = block.split("\n")
        val all = lines.all { it.startsWith(prefix) }
        val built = lines.joinToString("\n") { line ->
            if (line.isEmpty()) line else if (all) line.removePrefix(prefix) else prefix + line
        }
        val next = text.substring(0, from) + built + text.substring(to)
        return TextEdit(next, from, from + built.length)
    }

    fun heading(text: String, start: Int, end: Int): TextEdit =
        toggleBlock(text, start, end, BlockStyle.HEADING)

    fun bullet(text: String, start: Int, end: Int): TextEdit =
        toggleBlock(text, start, end, BlockStyle.BULLET)

    fun numbered(text: String, start: Int, end: Int): TextEdit =
        toggleBlock(text, start, end, BlockStyle.NUMBERED)

    fun checklist(text: String, start: Int, end: Int): TextEdit =
        toggleBlock(text, start, end, BlockStyle.CHECKLIST)

    fun quote(text: String, start: Int, end: Int): TextEdit =
        toggleBlock(text, start, end, BlockStyle.QUOTE)

    private fun linkMatchAt(text: String, start: Int, end: Int): MatchResult? {
        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(s, text.length)
        return linkPattern.findAll(text).firstOrNull { match ->
            s >= match.range.first && e <= match.range.last + 1 && !(s == e && s == match.range.last + 1)
        }
    }

    fun isLink(text: String, start: Int, end: Int): Boolean = linkMatchAt(text, start, end) != null

    fun link(text: String, start: Int, end: Int, defaultLabel: String = "texto"): TextEdit {
        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(s, text.length)
        val label = text.substring(s, e).ifBlank { defaultLabel }
        val inserted = "[$label](url)"
        val next = text.substring(0, s) + inserted + text.substring(e)
        val urlStart = s + 1 + label.length + 2
        return TextEdit(next, urlStart, urlStart + 3)
    }

    private val bareUrlPattern = Regex(
        "(?i)(?:https?://|www\\.)[^\\s<>\"'`]+" +
            "|(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,}(?:/[^\\s<>\"'`]*)?"
    )

    /** Returns the trimmed range of the selection when it is exactly a bare URL. */
    private fun bareUrlSelection(text: String, start: Int, end: Int): IntRange? {
        if (start >= end) return null
        var a = start
        var b = end
        while (a < b && text[a].isWhitespace()) a++
        while (b > a && text[b - 1].isWhitespace()) b--
        if (a >= b) return null
        if (bareUrlPattern.matchEntire(text.substring(a, b)) == null) return null
        while (b > a) {
            val last = text[b - 1]
            if (last in ".,;:!?\"'`") {
                b--
                continue
            }
            val open = when (last) {
                ')' -> '('
                ']' -> '['
                else -> null
            }
            if (open != null && text.substring(a, b).count { it == last } > text.substring(a, b).count { it == open }) {
                b--
                continue
            }
            break
        }
        return if (b > a) a until b else null
    }

    private fun withScheme(url: String): String =
        if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
            url
        } else {
            "https://$url"
        }

    /**
     * Creates a link around the selection, or removes the surrounding link syntax.
     * A selection that is already a bare URL is converted into a named link with the
     * URL as both label and target instead of being wrapped around a placeholder.
     */
    fun toggleLink(text: String, start: Int, end: Int, defaultLabel: String = "texto"): TextEdit {
        val existing = linkMatchAt(text, start, end)
        if (existing != null) {
            val label = existing.groupValues[1]
            val next = text.substring(0, existing.range.first) + label + text.substring(existing.range.last + 1)
            return TextEdit(next, existing.range.first, existing.range.first + label.length)
        }
        val bare = bareUrlSelection(text, start, end)
        if (bare != null) {
            val label = text.substring(bare.first, bare.last + 1)
            val inserted = "[$label](${withScheme(label)})"
            val next = text.substring(0, bare.first) + inserted + text.substring(bare.last + 1)
            return TextEdit(next, bare.first + 1, bare.first + 1 + label.length)
        }
        return link(text, start, end, defaultLabel)
    }

    fun insertAtCursor(text: String, start: Int, end: Int, value: String): TextEdit {
        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(s, text.length)
        val next = text.substring(0, s) + value + text.substring(e)
        return TextEdit(next, s + value.length)
    }

    fun insertDateTime(
        text: String,
        start: Int,
        end: Int,
        locale: Locale = Locale.getDefault(),
    ): TextEdit {
        val stamp = formatDateTime(LocalDateTime.now(), locale)
        return insertAtCursor(text, start, end, stamp)
    }

    /** Formats using the locale's short date/time order instead of a hardcoded pattern. */
    fun formatDateTime(dateTime: LocalDateTime, locale: Locale = Locale.getDefault()): String {
        val instant = dateTime.atZone(ZoneId.systemDefault()).toInstant()
        return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale)
            .format(Date.from(instant))
    }

    /** Inserts a Markdown divider on its own line, keeping surrounding text intact. */
    fun insertDivider(text: String, start: Int, end: Int): TextEdit =
        insertBlock(text, start, end, "---", cursorFromBlockStart = 3)

    /** Inserts a fenced code block with the cursor on the empty middle line. */
    fun insertCodeBlock(text: String, start: Int, end: Int): TextEdit =
        insertBlock(text, start, end, "```\n\n```", cursorFromBlockStart = 4)

    /** Inserts a blank 2x2 Markdown table skeleton with the cursor in the first header cell. */
    fun insertTable(text: String, start: Int, end: Int): TextEdit =
        insertBlock(
            text,
            start,
            end,
            "|   |   |\n| --- | --- |\n|   |   |",
            cursorFromBlockStart = 2,
        )

    private fun insertBlock(
        text: String,
        start: Int,
        end: Int,
        block: String,
        cursorFromBlockStart: Int,
    ): TextEdit {
        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(s, text.length)
        val leading = if (s > 0 && text[s - 1] != '\n') "\n" else ""
        val trailing = if (e < text.length && text[e] != '\n') "\n" else ""
        val inserted = leading + block + trailing
        val next = text.substring(0, s) + inserted + text.substring(e)
        val cursor = s + leading.length + cursorFromBlockStart.coerceIn(0, block.length)
        return TextEdit(next, cursor)
    }

    enum class CaseMode { UPPER, LOWER, SENTENCE }

    private fun sentenceCase(source: String): String {
        val locale = Locale.getDefault()
        val lower = source.lowercase(locale)
        val sb = StringBuilder(lower.length)
        var capitalizeNext = true
        for (ch in lower) {
            when {
                capitalizeNext && ch.isLetter() -> {
                    sb.append(ch.titlecase(locale))
                    capitalizeNext = false
                }
                else -> {
                    sb.append(ch)
                    if (ch == '.' || ch == '!' || ch == '?' || ch == '\n') capitalizeNext = true
                }
            }
        }
        return sb.toString()
    }

    fun changeCase(text: String, start: Int, end: Int, mode: CaseMode): TextEdit {
        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(s, text.length)
        val useWhole = s == e
        val from = if (useWhole) 0 else s
        val to = if (useWhole) text.length else e
        val source = text.substring(from, to)
        val target = when (mode) {
            CaseMode.UPPER -> source.uppercase(Locale.getDefault())
            CaseMode.LOWER -> source.lowercase(Locale.getDefault())
            CaseMode.SENTENCE -> sentenceCase(source)
        }
        val next = text.substring(0, from) + target + text.substring(to)
        return TextEdit(next, from, from + target.length)
    }

    fun trimSpaces(text: String, start: Int, end: Int): TextEdit {
        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(s, text.length)
        val useWhole = s == e
        val from = if (useWhole) 0 else s
        val to = if (useWhole) text.length else e
        val target = text.substring(from, to)
            .lines()
            .joinToString("\n") { it.trimEnd() }
            .replace(Regex("[ \t]{2,}"), " ")
        val next = text.substring(0, from) + target + text.substring(to)
        return TextEdit(next, from, from + target.length)
    }

    fun sortLines(text: String, start: Int, end: Int): TextEdit {
        val (from, to) = lineRange(text, start, end)
        val target = text.substring(from, to).lines().sorted().joinToString("\n")
        val next = text.substring(0, from) + target + text.substring(to)
        return TextEdit(next, from, from + target.length)
    }

    fun removeDuplicateLines(text: String, start: Int, end: Int): TextEdit {
        val (from, to) = lineRange(text, start, end)
        val target = text.substring(from, to).lines().distinct().joinToString("\n")
        val next = text.substring(0, from) + target + text.substring(to)
        return TextEdit(next, from, from + target.length)
    }

    fun removeBlankLines(text: String, start: Int, end: Int): TextEdit {
        val (from, to) = lineRange(text, start, end)
        val target = text.substring(from, to).lines().filter { it.isNotBlank() }.joinToString("\n")
        val next = text.substring(0, from) + target + text.substring(to)
        return TextEdit(next, from, from + target.length)
    }

    private fun lineRange(text: String, start: Int, end: Int): Pair<Int, Int> {
        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(s, text.length)
        if (s == e) return 0 to text.length
        val from = if (s == 0) 0 else text.lastIndexOf('\n', s - 1).let { if (it < 0) 0 else it + 1 }
        val to = text.indexOf('\n', e).let { if (it < 0) text.length else it }
        return from to to
    }

    private fun lineStartAt(text: String, offset: Int): Int {
        if (offset <= 0) return 0
        val index = text.lastIndexOf('\n', offset - 1)
        return if (index < 0) 0 else index + 1
    }

    /** End (exclusive, before the newline) of the line containing [offset]. */
    private fun lineEndAt(text: String, offset: Int): Int {
        val safe = offset.coerceIn(0, (text.length - 1).coerceAtLeast(0))
        val index = text.indexOf('\n', safe)
        return if (index < 0) text.length else index
    }

    /** Start/end offsets of the lines touched by the selection (current line when collapsed). */
    private fun touchedLines(text: String, start: Int, end: Int): Triple<Int, Int, Int> {
        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(s, text.length)
        val effectiveEnd = if (e > s) e - 1 else s
        val from = lineStartAt(text, s)
        val to = lineEndAt(text, effectiveEnd)
        return Triple(from, to, effectiveEnd)
    }

    private fun adjustIndent(text: String, start: Int, end: Int, indent: Boolean): TextEdit {
        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(s, text.length)
        val (from, to) = touchedLines(text, s, e)
        val block = text.substring(from, to)
        val oldLines = block.split("\n")
        val normalized = oldLines.map { line ->
            when {
                line.isBlank() -> line
                indent -> "  $line"
                line.startsWith("\t") -> line.substring(1)
                line.startsWith("  ") -> line.substring(2)
                line.startsWith(" ") -> line.substring(1)
                else -> line
            }
        }
        val replacement = normalized.joinToString("\n")
        val next = text.substring(0, from) + replacement + text.substring(to)
        fun mapOffset(offset: Int): Int {
            var oldPos = from
            var newPos = from
            for (i in oldLines.indices) {
                val oldLine = oldLines[i]
                val newLine = normalized[i]
                val oldEnd = oldPos + oldLine.length
                if (offset <= oldEnd || i == oldLines.lastIndex) {
                    val relative = (offset - oldPos).coerceIn(0, oldLine.length)
                    val delta = newLine.length - oldLine.length
                    val shifted = when {
                        delta > 0 -> if (relative == 0 && offset == oldPos) delta else relative + delta
                        delta < 0 -> (relative + delta).coerceAtLeast(0)
                        else -> relative
                    }
                    return newPos + shifted.coerceIn(0, newLine.length)
                }
                oldPos = oldEnd + 1
                newPos += newLine.length + 1
            }
            return newPos
        }
        return TextEdit(next, mapOffset(s), mapOffset(e))
    }

    /** Indents every touched non-empty line by two spaces. */
    fun indentLines(text: String, start: Int, end: Int): TextEdit = adjustIndent(text, start, end, true)

    /** Removes one tab or up to two leading spaces from every touched line. */
    fun outdentLines(text: String, start: Int, end: Int): TextEdit = adjustIndent(text, start, end, false)

    private fun moveBlock(text: String, start: Int, end: Int, up: Boolean): TextEdit {
        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(s, text.length)
        val (blockStart, blockEnd) = touchedLines(text, s, e)
        val block = text.substring(blockStart, blockEnd)
        if (up) {
            if (blockStart == 0) return TextEdit(text, s, e)
            val prevStart = lineStartAt(text, blockStart - 1)
            val prevLine = text.substring(prevStart, blockStart - 1)
            val next = text.substring(0, prevStart) + block + "\n" + prevLine + text.substring(blockEnd)
            val shift = prevLine.length + 1
            return TextEdit(next, (s - shift).coerceAtLeast(0), (e - shift).coerceAtLeast(0))
        }
        if (blockEnd >= text.length) return TextEdit(text, s, e)
        val nextLineStart = blockEnd + 1
        val nextLineEnd = text.indexOf('\n', nextLineStart).let { if (it < 0) text.length else it }
        val nextLine = text.substring(nextLineStart, nextLineEnd)
        val next = text.substring(0, blockStart) + nextLine + "\n" + block + text.substring(nextLineEnd)
        val shift = nextLine.length + 1
        return TextEdit(next, s + shift, e + shift)
    }

    fun moveLineUp(text: String, start: Int, end: Int): TextEdit = moveBlock(text, start, end, true)

    fun moveLineDown(text: String, start: Int, end: Int): TextEdit = moveBlock(text, start, end, false)

    fun duplicateLine(text: String, start: Int, end: Int): TextEdit {
        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(s, text.length)
        val (blockStart, blockEnd) = touchedLines(text, s, e)
        val block = text.substring(blockStart, blockEnd)
        val next = text.substring(0, blockEnd) + "\n" + block + text.substring(blockEnd)
        val shift = block.length + 1
        return TextEdit(next, s + shift, e + shift)
    }

    fun wordCount(text: String): Int =
        text.trim().takeIf { it.isNotEmpty() }?.split(Regex("\\s+"))?.size ?: 0

    fun charCount(text: String): Int = text.length

    fun readingMinutes(text: String): Int {
        if (text.isBlank()) return 0
        return ((wordCount(text) + 199) / 200).coerceAtLeast(1)
    }

    private fun compileSearchRegex(query: String, matchCase: Boolean, useRegex: Boolean): Regex? {
        val options = if (matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE)
        return if (useRegex) {
            runCatching { Regex(query, options) }.getOrNull()
        } else {
            Regex(Regex.escape(query), options)
        }
    }

    private fun isWholeWordMatch(text: String, range: IntRange): Boolean {
        val before = text.getOrNull(range.first - 1)
        val after = text.getOrNull(range.last + 1)
        return (before == null || !before.isLetterOrDigit()) &&
            (after == null || !after.isLetterOrDigit())
    }

    fun findMatches(
        text: String,
        query: String,
        matchCase: Boolean,
        wholeWord: Boolean = false,
        useRegex: Boolean = false,
    ): List<IntRange> {
        if (query.isEmpty()) return emptyList()
        val regex = compileSearchRegex(query, matchCase, useRegex) ?: return emptyList()
        return regex.findAll(text)
            .filter { it.value.isNotEmpty() }
            .map { it.range }
            .filter { !wholeWord || isWholeWordMatch(text, it) }
            .toList()
    }

    fun replaceAll(
        text: String,
        query: String,
        replacement: String,
        matchCase: Boolean,
        wholeWord: Boolean = false,
        useRegex: Boolean = false,
    ): String {
        if (query.isEmpty()) return text
        val regex = compileSearchRegex(query, matchCase, useRegex) ?: return text
        val template = if (useRegex) replacement else Regex.escapeReplacement(replacement)
        if (!wholeWord) return regex.replace(text, template)
        return regex.replace(text) { match ->
            if (match.value.isNotEmpty() && isWholeWordMatch(text, match.range)) {
                regex.replace(match.value, template)
            } else {
                match.value
            }
        }
    }

    /** Expands the replacement for one matched range (supports $1 groups in regex mode). */
    fun replacementFor(
        text: String,
        range: IntRange,
        query: String,
        replacement: String,
        matchCase: Boolean,
        useRegex: Boolean,
    ): String {
        if (!useRegex) return replacement
        val regex = compileSearchRegex(query, matchCase, true) ?: return replacement
        val matched = text.substring(range.first, range.last + 1)
        return regex.replace(matched, replacement)
    }

    /**
     * Continues a Markdown list after Enter. Only applies to a single typed newline at the
     * cursor, so pasting multiple lines is never rewritten. [newlineIndex] is the position
     * of the inserted newline in [newText] (supplied by the editor to disambiguate
     * adjacent newlines); tests and legacy callers can omit it.
     */
    fun autoContinueList(oldText: String, newText: String, newlineIndex: Int? = null): TextEdit? {
        if (newText.length != oldText.length + 1) return null
        val index = newlineIndex ?: run {
            val i = if (newText.endsWith("\n") && newText.dropLast(1) == oldText) {
                newText.length - 1
            } else {
                var p = 0
                while (p < oldText.length && oldText[p] == newText[p]) p++
                p
            }
            if (i < 0 || i >= newText.length || newText[i] != '\n') return null
            if (newText.substring(0, i) + newText.substring(i + 1) != oldText) return null
            i
        }
        if (index < 0 || index >= newText.length || newText[index] != '\n') return null
        if (newText.substring(0, index) + newText.substring(index + 1) != oldText) return null

        val cursor = index
        val lineStart = if (cursor == 0) 0 else oldText.lastIndexOf('\n', cursor - 1).let { if (it < 0) 0 else it + 1 }
        val lineEnd = oldText.indexOf('\n', cursor).let { if (it < 0) oldText.length else it }
        val linePart = oldText.substring(lineStart, lineEnd)
        val match = Regex("^(\\s*)((?:>\\s?)+|[-*+]\\s+\\[[ xX]\\]\\s+|[-*+]\\s+|\\d+[.)]\\s+)(.*)$").find(linePart) ?: return null
        val indent = match.groupValues[1]
        val marker = match.groupValues[2]
        val contentGroup = match.groups[3]!!
        val relativeCursor = cursor - lineStart
        if (relativeCursor < contentGroup.range.first) return null
        val beforeCursor = linePart.substring(contentGroup.range.first, relativeCursor)
        val afterCursor = linePart.substring(relativeCursor)

        if (beforeCursor.isBlank() && afterCursor.isBlank()) {
            // Enter on an empty list item exits the list: drop only the marker, keeping
            // everything that follows the line intact.
            val next = oldText.substring(0, lineStart) + oldText.substring(cursor)
            return TextEdit(next, lineStart)
        }

        val markerTrimmed = marker.trimStart()
        val nextMarker = when {
            markerTrimmed.startsWith(">") -> {
                // Nested quotes keep their existing depth; just ensure a separating space.
                if (marker.endsWith(" ")) marker else "$marker "
            }
            markerTrimmed.startsWith("- [") || markerTrimmed.startsWith("* [") || markerTrimmed.startsWith("+ [") -> {
                val bullet = markerTrimmed.first()
                "$bullet [ ] "
            }
            markerTrimmed.firstOrNull()?.isDigit() == true -> {
                val digits = markerTrimmed.takeWhile { it.isDigit() }
                val delimiter = markerTrimmed.getOrNull(digits.length) ?: '.'
                "${(digits.toIntOrNull() ?: 1) + 1}$delimiter "
            }
            markerTrimmed.startsWith("-") -> "- "
            markerTrimmed.startsWith("+") -> "+ "
            else -> "* "
        }
        val continuation = indent + nextMarker
        val next = newText.substring(0, index + 1) + continuation + newText.substring(index + 1)
        return TextEdit(next, index + 1 + continuation.length)
    }
}
