package com.cyzer.cyzernotes.util

/**
 * Strips common Markdown markers for a clean card preview.
 */
fun stripMarkdown(text: String?): String {
    if (text.isNullOrBlank()) return ""
    return text
        .replace(Regex("^\\s*(`{3,}|~{3,}).*$", RegexOption.MULTILINE), "") // Fence lines
        .replace(Regex("^\\s*[-*_]\\s*([-*_]\\s*){2,}$", RegexOption.MULTILINE), "") // Horizontal rules
        .replace(Regex("^#+\\s+", RegexOption.MULTILINE), "") // Headers
        .replace(Regex("[*_~`]", RegexOption.MULTILINE), "")  // Style markers
        .replace(Regex("^\\s*[-*+]\\s+\\[( |x|X)]\\s+", RegexOption.MULTILINE)) {
            if (it.value.contains('x', ignoreCase = true)) "☑ " else "☐ "
        } // Checklists
        .replace(Regex("^\\s*[-*+]\\s+", RegexOption.MULTILINE), "") // Unordered lists
        .replace(Regex("^\\s*\\d+[.)]\\s+", RegexOption.MULTILINE), "") // Ordered lists
        .replace(Regex("^>\\s*", RegexOption.MULTILINE), "") // Blockquotes
        .replace(Regex("!?\\[(.*?)]\\(.*?\\)"), "$1") // Links and images
        .replace(Regex("\\\\([\\`*_{}\\[\\]()#+\\-.!>~|:])"), "$1") // Escapes
        .trim()
}
