package com.cyzer.cyzernotes.util

import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownRendererTest {
    @Test fun rendersBoldItalicAndStrike() {
        val bold = MarkdownRenderer.render("**bold**")
        assertEquals("bold", bold.text)
        assertTrue(bold.spanStyles.any { it.item.fontWeight == FontWeight.Bold })

        val italic = MarkdownRenderer.render("*italic*")
        assertEquals("italic", italic.text)
        assertTrue(italic.spanStyles.any { it.item.fontStyle == FontStyle.Italic })

        val strike = MarkdownRenderer.render("~~gone~~")
        assertEquals("gone", strike.text)
        assertTrue(strike.spanStyles.any { it.item.textDecoration == TextDecoration.LineThrough })
    }

    @Test fun nestedCombinedEmphasisResolves() {
        val mixed = MarkdownRenderer.render("**bold *italic***")
        assertEquals("bold italic", mixed.text)
        assertTrue(mixed.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        assertTrue(mixed.spanStyles.any { it.item.fontStyle == FontStyle.Italic })

        val reverse = MarkdownRenderer.render("*italic **bold***")
        assertEquals("italic bold", reverse.text)
        assertTrue(reverse.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        assertTrue(reverse.spanStyles.any { it.item.fontStyle == FontStyle.Italic })

        val triple = MarkdownRenderer.render("***both***")
        assertEquals("both", triple.text)
        assertTrue(triple.spanStyles.any { it.item.fontWeight == FontWeight.Bold && it.item.fontStyle == FontStyle.Italic })
    }

    @Test fun escapesAndSnakeCaseAreLiteral() {
        assertEquals("*not italic*", MarkdownRenderer.render("\\*not italic\\*").text)
        val snake = MarkdownRenderer.render("snake_case_name")
        assertEquals("snake_case_name", snake.text)
        assertFalse(snake.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
    }

    @Test fun headingsRulesQuotesAndNestedListsRenderCleanly() {
        val h = MarkdownRenderer.render("### Title")
        assertEquals("Title", h.text)
        assertTrue(h.spanStyles.any { it.item.fontSize == 19.sp && it.item.fontWeight == FontWeight.Bold })

        val h4 = MarkdownRenderer.render("#### Fourth")
        assertEquals("Fourth", h4.text)
        assertTrue(h4.spanStyles.any { it.item.fontSize == 17.sp })

        val rule = MarkdownRenderer.render("---")
        assertTrue(rule.text.startsWith("────"))

        val quote = MarkdownRenderer.render("> quoted **bold**")
        assertTrue(quote.text.startsWith("│ quoted bold"))

        val list = MarkdownRenderer.render("- one\n  - nested\n1. first")
        assertEquals("• one\n  ◦ nested\n1. first", list.text)

        val task = MarkdownRenderer.render("- [x] done\n- [ ] todo")
        assertEquals("☑ done\n☐ todo", task.text)
    }

    @Test fun codeBlocksKeepContentUnparsed() {
        val block = MarkdownRenderer.render("```kotlin\nval a = **not bold**\n```")
        assertEquals("\nval a = **not bold**\n", block.text)
        assertTrue(block.spanStyles.any { it.item.fontFamily != null })
        assertFalse(block.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
    }

    @Test fun linksRenderLabelOnly() {
        val link = MarkdownRenderer.render("see [the **docs**](https://example.com)")
        assertEquals("see the docs", link.text)
        assertTrue(link.spanStyles.any { it.item.textDecoration == TextDecoration.Underline })
        assertTrue(link.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
    }

    @Test fun inlineCodeIsNotParsed() {
        val code = MarkdownRenderer.render("use `*stars*` here")
        assertEquals("use *stars* here", code.text)
        assertFalse(code.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
    }

    @Test fun bareUrlsBecomeClickableLinks() {
        val rendered = MarkdownRenderer.render("visite cyzer.com.br agora")
        assertEquals("visite cyzer.com.br agora", rendered.text)
        val links = rendered.getLinkAnnotations(0, rendered.length)
        assertEquals(1, links.size)
        val annotation = links.single().item as LinkAnnotation.Url
        assertEquals("https://cyzer.com.br", annotation.url)
        assertEquals(7, links.single().start)
        assertTrue(rendered.spanStyles.any { it.item.textDecoration == TextDecoration.Underline })
    }

    @Test fun schemesWwwAndTrailingPunctuationAreHandled() {
        val rendered = MarkdownRenderer.render("(see https://example.com/a(b), or www.test.org/x. e.g. ok)")
        assertEquals("(see https://example.com/a(b), or www.test.org/x. e.g. ok)", rendered.text)
        val urls = rendered.getLinkAnnotations(0, rendered.length).map { (it.item as LinkAnnotation.Url).url }
        assertEquals(listOf("https://example.com/a(b)", "https://www.test.org/x"), urls)
    }

    @Test fun urlsInsideCodeAndEmailsStayPlain() {
        val code = MarkdownRenderer.render("`cyzer.com.br` e mail a@cyzer.com.br")
        assertTrue(code.getLinkAnnotations(0, code.length).isEmpty())
    }

    @Test fun markdownLinksCarryTheirUrl() {
        val created = MarkdownRenderer.render("see [docs](https://example.com/docs)")
        val link = created.getLinkAnnotations(0, created.length).single()
        assertEquals("docs", created.text.substring(link.start, link.end))
        assertEquals("https://example.com/docs", (link.item as LinkAnnotation.Url).url)
    }

    @Test fun markdownTableRendersAsAlignedRows() {
        val table = MarkdownRenderer.render("| Name | Age |\n| --- | --- |\n| Ana | 30 |")
        assertEquals("Name │ Age\nAna │ 30", table.text)
        assertTrue(table.spanStyles.any { it.item.fontWeight == FontWeight.Bold && it.start <= 1 })
    }
}
