package com.cyzer.cyzernotes.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlainTextToolsTest {
    @Test fun wrapSelectionAddsMarkersAroundText() {
        val edit = PlainTextTools.wrap("hello world", 6, 11, "**")
        assertEquals("hello **world**", edit.text)
        assertEquals(8, edit.selectionStart)
        assertEquals(13, edit.selectionEnd)
    }

    @Test fun wrapEmptySelectionPlacesCursorBetweenMarkers() {
        val edit = PlainTextTools.wrap("abc", 3, 3, "*")
        assertEquals("abc**", edit.text)
        assertEquals(4, edit.selectionStart)
    }

    @Test fun bulletPrefixesEachSelectedLine() {
        val edit = PlainTextTools.bullet("um\ndois", 0, 8)
        assertEquals("- um\n- dois", edit.text)
    }

    @Test fun numberedListIncrements() {
        val edit = PlainTextTools.numbered("um\ndois\ntres", 0, 14)
        assertEquals("1. um\n2. dois\n3. tres", edit.text)
    }

    @Test fun findMatchesRespectsCase() {
        assertEquals(3, PlainTextTools.findMatches("Casa casa CASA", "casa", false).size)
        assertEquals(1, PlainTextTools.findMatches("Casa casa CASA", "casa", true).size)
    }

    @Test fun replaceAllEscapesReplacementAndRegex() {
        assertEquals("a-a-a", PlainTextTools.replaceAll("a.a.a", ".", "-", true))
        assertEquals("x $ y", PlainTextTools.replaceAll("x a y", "a", "$", true))
    }

    @Test fun caseTransformsSelection() {
        val upper = PlainTextTools.changeCase("hello world", 0, 5, PlainTextTools.CaseMode.UPPER)
        assertEquals("HELLO world", upper.text)
        val sentence = PlainTextTools.changeCase("hello WORLD", 0, 0, PlainTextTools.CaseMode.SENTENCE)
        assertEquals("Hello world", sentence.text)
    }

    @Test fun lineToolsSortDedupeAndDropBlankLines() {
        assertEquals("a\nb\nc", PlainTextTools.sortLines("c\na\nb", 0, 0).text)
        assertEquals("a\nb", PlainTextTools.removeDuplicateLines("a\nb\na\nb", 0, 0).text)
        assertEquals("a\nb", PlainTextTools.removeBlankLines("a\n\n\nb\n", 0, 0).text)
    }

    @Test fun autoContinueContinuesBulletAndNumberedLists() {
        val bullet = PlainTextTools.autoContinueList("- item", "- item\n")
        assertNotNull(bullet)
        assertEquals("- item\n- ", bullet!!.text)

        val numbered = PlainTextTools.autoContinueList("3. item", "3. item\n")
        assertNotNull(numbered)
        assertEquals("3. item\n4. ", numbered!!.text)

        val checklist = PlainTextTools.autoContinueList("- [ ] item", "- [ ] item\n")
        assertNotNull(checklist)
        assertEquals("- [ ] item\n- [ ] ", checklist!!.text)
    }

    @Test fun autoContinueDoesNotRewritePasteOrExitEmptyItem() {
        assertNull(PlainTextTools.autoContinueList("a", "a\nb\nc"))
        val exit = PlainTextTools.autoContinueList("- item\n- ", "- item\n- \n")
        assertNotNull(exit)
        assertEquals("- item\n", exit!!.text)
    }

    @Test fun wordCountAndReadingTime() {
        assertEquals(3, PlainTextTools.wordCount("uma frase curta"))
        assertEquals(0, PlainTextTools.readingMinutes(""))
        assertEquals(1, PlainTextTools.readingMinutes("uma frase curta"))
    }

    @Test fun toggleWrapRemovesMarkersAroundSelection() {
        val edit = PlainTextTools.toggleWrap("hello **world**", 8, 13, "**")
        assertEquals("hello world", edit.text)
        assertEquals(6, edit.selectionStart)
        assertEquals(11, edit.selectionEnd)
    }

    @Test fun toggleWrapRemovesMarkersWhenSelectionIncludesThem() {
        val edit = PlainTextTools.toggleWrap("hello **world**", 6, 15, "**")
        assertEquals("hello world", edit.text)
        assertEquals(6, edit.selectionStart)
        assertEquals(11, edit.selectionEnd)
    }

    @Test fun toggleWrapRemovesEmptyPairAroundCursor() {
        val edit = PlainTextTools.toggleWrap("abc****def", 5, 5, "**")
        assertEquals("abcdef", edit.text)
        assertEquals(3, edit.selectionStart)
    }

    @Test fun boldSelectionIsNotAlsoConsideredItalic() {
        val text = "**bold**"
        assertEquals(true, PlainTextTools.isWrapped(text, 2, 6, "**"))
        assertEquals(false, PlainTextTools.isWrapped(text, 2, 6, "*"))
    }

    @Test fun blockStylesConvertInsteadOfStacking() {
        val bulletToNumbered = PlainTextTools.numbered("- um\n- dois", 0, 11)
        assertEquals("1. um\n2. dois", bulletToNumbered.text)
        val bulletToHeading = PlainTextTools.heading("- um\n- dois", 0, 11)
        assertEquals("## um\n## dois", bulletToHeading.text)
        val quoteToChecklist = PlainTextTools.checklist("> um\n> dois", 0, 11)
        assertEquals("- [ ] um\n- [ ] dois", quoteToChecklist.text)
    }

    @Test fun togglingBlockStyleOffRemovesPrefixes() {
        val edit = PlainTextTools.bullet("- um\n- dois", 0, 11)
        assertEquals("um\ndois", edit.text)
        val numbered = PlainTextTools.numbered("1. um\n2. dois", 0, 12)
        assertEquals("um\ndois", numbered.text)
    }

    @Test fun blockPrefixChangesPreserveSelectionOnContent() {
        val edit = PlainTextTools.bullet("um\ndois", 3, 7)
        assertEquals("um\n- dois", edit.text)
        assertEquals("dois", edit.text.substring(edit.selectionStart, edit.selectionEnd))
        val removed = PlainTextTools.bullet(edit.text, edit.selectionStart, edit.selectionEnd)
        assertEquals("um\ndois", removed.text)
        assertEquals("dois", removed.text.substring(removed.selectionStart, removed.selectionEnd))
    }

    @Test fun blockPrefixWithEmptyCursorKeepsCursorOnContent() {
        val edit = PlainTextTools.bullet("hello", 5, 5)
        assertEquals("- hello", edit.text)
        assertEquals(7, edit.selectionStart)
    }

    @Test fun detectBlockStyleReportsUniformSelection() {
        assertEquals(BlockStyle.BULLET, PlainTextTools.detectBlockStyle("- a\n- b", 0, 7))
        assertEquals(BlockStyle.CHECKLIST, PlainTextTools.detectBlockStyle("- [ ] a", 0, 7))
        assertNull(PlainTextTools.detectBlockStyle("- a\ntext", 0, 8))
        assertEquals(BlockStyle.HEADING, PlainTextTools.detectBlockStyle("prefix\n## title", 7, 7))
    }

    @Test fun numberedListSkipsBlankLinesWhenCounting() {
        val edit = PlainTextTools.numbered("um\n\ndois", 0, 10)
        assertEquals("1. um\n\n2. dois", edit.text)
    }

    @Test fun autoContinueInsertsAtCursorAndKeepsFollowingLines() {
        val old = "- item\nnext line"
        val new = "- item\n\nnext line"
        val edit = PlainTextTools.autoContinueList(old, new, newlineIndex = 6)
        assertNotNull(edit)
        assertEquals("- item\n- \nnext line", edit!!.text)
        assertEquals("- item\n- ".length, edit.selectionStart)
    }

    @Test fun autoContinuePreservesTextAfterCursorOnSameLine() {
        val old = "- itemtail"
        val new = "- item\ntail"
        val edit = PlainTextTools.autoContinueList(old, new, newlineIndex = 6)
        assertNotNull(edit)
        assertEquals("- item\n- tail", edit!!.text)
        assertEquals("- item\n- ".length, edit.selectionStart)
    }

    @Test fun exitingEmptyItemDoesNotDeleteFollowingLines() {
        val old = "- one\n- \nkept"
        val new = "- one\n- \n\nkept"
        val edit = PlainTextTools.autoContinueList(old, new, newlineIndex = 8)
        assertNotNull(edit)
        assertEquals("- one\n\nkept", edit!!.text)
        assertEquals("- one\n".length, edit.selectionStart)
    }

    @Test fun sentenceCaseCapitalizesAfterSentenceEndAndNewline() {
        val edit = PlainTextTools.changeCase("hello WORLD. next line\nthird", 0, 0, PlainTextTools.CaseMode.SENTENCE)
        assertEquals("Hello world. Next line\nThird", edit.text)
    }

    @Test fun toggleLinkWrapsAndUnwraps() {
        val created = PlainTextTools.toggleLink("click here", 6, 10)
        assertEquals("click [here](url)", created.text)
        assertEquals("url", created.text.substring(created.selectionStart, created.selectionEnd))
        val removed = PlainTextTools.toggleLink(created.text, 7, 11)
        assertEquals("click here", removed.text)
        assertEquals(6, removed.selectionStart)
        assertEquals(10, removed.selectionEnd)
    }

    @Test fun linkUsesLocalizedDefaultLabelWhenNothingIsSelected() {
        val edit = PlainTextTools.toggleLink("visit ", 6, 6, "link")
        assertEquals("visit [link](url)", edit.text)
        assertEquals("url", edit.text.substring(edit.selectionStart, edit.selectionEnd))
    }

    @Test fun linkConvertsBareUrlSelectionIntoNamedLink() {
        val text = "see cyzer.com.br now"
        val edit = PlainTextTools.toggleLink(text, 4, 16)
        assertEquals("see [cyzer.com.br](https://cyzer.com.br) now", edit.text)
        assertEquals("cyzer.com.br", edit.text.substring(edit.selectionStart, edit.selectionEnd))

        val full = "https://example.com/a"
        val scheme = PlainTextTools.toggleLink(full, 0, full.length)
        assertEquals("[https://example.com/a](https://example.com/a)", scheme.text)
    }

    @Test fun linkTrimsSentencePunctuationFromBareUrlSelection() {
        val text = "go to www.example.com."
        val edit = PlainTextTools.toggleLink(text, 6, text.length)
        assertEquals("go to [www.example.com](https://www.example.com).", edit.text)
    }

    @Test fun linkDoesNotTreatEmailAsBareUrl() {
        val text = "a@cyzer.com.br"
        val edit = PlainTextTools.toggleLink(text, 0, text.length, "link")
        assertEquals("[a@cyzer.com.br](url)", edit.text)
    }

    @Test fun autoContinueQuoteKeepsDepthAndExitsOnEmptyLine() {
        val old = "> hello"
        val newText = "> hello\n"
        val cont = PlainTextTools.autoContinueList(old, newText, newText.length - 1)!!
        assertEquals("> hello\n> ", cont.text)
        assertEquals("> hello\n> ".length, cont.selectionStart)

        val nested = "> > quote"
        val nestedNew = "> > quote\n"
        val nestedCont = PlainTextTools.autoContinueList(nested, nestedNew, nestedNew.length - 1)!!
        assertEquals("> > quote\n> > ", nestedCont.text)

        val empty = "> "
        val emptyNew = "> \n"
        val exit = PlainTextTools.autoContinueList(empty, emptyNew, emptyNew.length - 1)!!
        assertEquals("", exit.text)
        assertEquals(0, exit.selectionStart)
    }

    @Test fun indentAndOutdentTouchedLines() {
        val text = "one\ntwo\nthree"
        val indented = PlainTextTools.indentLines(text, 4, 4)
        assertEquals("one\n  two\nthree", indented.text)
        assertEquals(6, indented.selectionStart)

        val outdented = PlainTextTools.outdentLines(indented.text, 6, 6)
        assertEquals(text, outdented.text)
        assertEquals(4, outdented.selectionStart)

        val multi = PlainTextTools.indentLines("a\nb", 0, 3)
        assertEquals("  a\n  b", multi.text)
        val multiOut = PlainTextTools.outdentLines(multi.text, 0, multi.text.length)
        assertEquals("a\nb", multiOut.text)
    }

    @Test fun moveLineUpDownAndDuplicate() {
        val text = "a\nb\nc"
        val up = PlainTextTools.moveLineUp(text, 2, 2)
        assertEquals("b\na\nc", up.text)
        assertEquals(0, up.selectionStart)

        val down = PlainTextTools.moveLineDown(text, 0, 0)
        assertEquals("b\na\nc", down.text)
        assertEquals(2, down.selectionStart)

        val firstUp = PlainTextTools.moveLineUp(text, 0, 0)
        assertEquals(text, firstUp.text)
        val lastDown = PlainTextTools.moveLineDown(text, 4, 4)
        assertEquals(text, lastDown.text)

        val dup = PlainTextTools.duplicateLine(text, 2, 2)
        assertEquals("a\nb\nb\nc", dup.text)
        assertEquals(4, dup.selectionStart)
    }

    @Test fun insertBlocksOnOwnLines() {
        val text = "hello"
        val divider = PlainTextTools.insertDivider(text, 5, 5)
        assertEquals("hello\n---", divider.text)

        val code = PlainTextTools.insertCodeBlock("", 0, 0)
        assertEquals("```\n\n```", code.text)
        assertEquals(4, code.selectionStart)

        val table = PlainTextTools.insertTable("intro\n", 6, 6)
        assertTrue(table.text.startsWith("intro\n|   |   |\n| --- | --- |\n|   |   |"))
        assertEquals(6 + 2, table.selectionStart)
    }

    @Test fun findMatchesWholeWordAndRegex() {
        val text = "cat concatenate Cat"
        assertEquals(listOf(0..2), PlainTextTools.findMatches(text, "cat", true, wholeWord = true))
        assertEquals(2, PlainTextTools.findMatches(text, "cat", false, wholeWord = true).size)
        val regex = PlainTextTools.findMatches("a1 b22 c333", "\\d+", true, useRegex = true)
        assertEquals(listOf(1..1, 4..5, 8..10), regex)
        assertTrue(PlainTextTools.findMatches("abc", "[", true, useRegex = true).isEmpty())
    }

    @Test fun replaceAllWholeWordAndRegexGroups() {
        assertEquals("dog concatenate dog", PlainTextTools.replaceAll("cat concatenate cat", "cat", "dog", true, wholeWord = true))
        assertEquals("b-a", PlainTextTools.replaceAll("a-b", "(\\w)-(\\w)", "$2-$1", true, useRegex = true))
        val text = "cyzer.com.br"
        val range = PlainTextTools.findMatches(text, "(\\w+)\\.com", true, useRegex = true).single()
        assertEquals("cyzer.org", PlainTextTools.replacementFor(text, range, "(\\w+)\\.com", "$1.org", true, true))
    }

    @Test fun dateTimeFollowsLocale() {
        val dt = java.time.LocalDateTime.of(2027, 1, 2, 15, 4)
        val us = PlainTextTools.formatDateTime(dt, java.util.Locale.US)
        val br = PlainTextTools.formatDateTime(dt, java.util.Locale("pt", "BR"))
        assertTrue(us.contains("27") && br.contains("2027"))
        assertTrue(us != br)
    }

}
