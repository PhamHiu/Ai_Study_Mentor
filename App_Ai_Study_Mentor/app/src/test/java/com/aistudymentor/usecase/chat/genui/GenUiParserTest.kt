package com.aistudymentor.usecase.chat.genui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenUiParserTest {

    @Test fun parsesMarkdownEquationTableNoticeAndSuggested() {
        val json = """
            {
              "schemaVersion": 1,
              "blocks": [
                { "type": "markdown", "text": "Định lý **Viète**." },
                { "type": "equation", "latex": "x_1 + x_2 = -b/a" },
                { "type": "table", "headers": ["Tên","Giá trị"], "rows": [["Tổng","-b/a"],["Tích","c/a"]] },
                { "type": "notice", "style": "tip", "text": "Nhớ đổi dấu b." }
              ],
              "suggestedQuestions": [ { "label": "Ví dụ?", "prompt": "Cho ví dụ Viète" } ]
            }
        """.trimIndent()

        val resp = GenUiParser.parse(json)!!
        assertEquals(1, resp.schemaVersion)
        assertEquals(4, resp.blocks.size)
        assertTrue(resp.blocks[0] is GenUiBlock.Markdown)
        assertEquals("x_1 + x_2 = -b/a", (resp.blocks[1] as GenUiBlock.Equation).latex)
        val table = resp.blocks[2] as GenUiBlock.Table
        assertEquals(listOf("Tên", "Giá trị"), table.headers)
        assertEquals(2, table.rows.size)
        assertEquals(NoticeStyle.TIP, (resp.blocks[3] as GenUiBlock.Notice).style)
        assertEquals(1, resp.suggestedQuestions.size)
        assertEquals("Cho ví dụ Viète", resp.suggestedQuestions[0].prompt)
    }

    @Test fun extractsFromMarkerAndIgnoresSurroundingText() {
        val raw = "Chào bạn! <genui>{ \"blocks\": [ { \"type\": \"markdown\", \"text\": \"hi\" } ] }</genui> xong."
        val resp = GenUiParser.parseFromMessage(raw)!!
        assertEquals(1, resp.blocks.size)
        assertEquals("hi", (resp.blocks[0] as GenUiBlock.Markdown).text)
    }

    @Test fun unknownBlockTypeBecomesUnsupported() {
        val json = """{ "blocks": [ { "type": "hologram", "text": "x" } ] }"""
        val resp = GenUiParser.parse(json)!!
        assertEquals(1, resp.blocks.size)
        assertEquals("hologram", (resp.blocks[0] as GenUiBlock.Unsupported).rawType)
    }

    @Test fun unknownNoticeStyleFallsBackToInfo() {
        val json = """{ "blocks": [ { "type": "notice", "style": "weird", "text": "x" } ] }"""
        val notice = GenUiParser.parse(json)!!.blocks[0] as GenUiBlock.Notice
        assertEquals(NoticeStyle.INFO, notice.style)
    }

    @Test fun missingIdGetsStableFallback() {
        val json = """{ "blocks": [ { "type": "markdown", "text": "a" }, { "type": "markdown", "text": "b" } ] }"""
        val blocks = GenUiParser.parse(json)!!.blocks
        assertEquals("b0", blocks[0].id)
        assertEquals("b1", blocks[1].id)
    }

    @Test fun garbageOrNonGenUiReturnsNull() {
        assertNull(GenUiParser.parse("không phải json"))
        assertNull(GenUiParser.parse("""{ "schemaVersion": 1 }""")) // thiếu blocks
        assertNull(GenUiParser.parse("""{ "blocks": [] }"""))       // không block
        assertNull(GenUiParser.parseFromMessage("Tin thường không có marker"))
    }

    @Test fun markdownAcceptsAlternateKeys() {
        val json = """{ "blocks": [ { "type": "text", "content": "xin chào" } ] }"""
        val md = GenUiParser.parse(json)!!.blocks[0] as GenUiBlock.Markdown
        assertEquals("xin chào", md.text)
    }
}
