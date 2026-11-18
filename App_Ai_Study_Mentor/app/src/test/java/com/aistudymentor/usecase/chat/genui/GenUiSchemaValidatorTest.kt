package com.aistudymentor.usecase.chat.genui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GenUiSchemaValidatorTest {

    private fun response(blocks: List<GenUiBlock>, suggested: List<GenUiSuggestedQuestion> = emptyList()) =
        GenUiResponse(1, blocks, suggested)

    @Test fun truncatesBlocksToMax() {
        val many = (0 until GenUiSchemaValidator.MAX_BLOCKS + 5).map { GenUiBlock.Markdown("b$it", "x$it") }
        val out = GenUiSchemaValidator.validate(response(many))!!
        assertEquals(GenUiSchemaValidator.MAX_BLOCKS, out.blocks.size)
    }

    @Test fun padsAndTrimsTableRowsToHeaderWidth() {
        val table = GenUiBlock.Table(
            id = "t",
            headers = listOf("A", "B", "C"),
            rows = listOf(
                listOf("1"),                 // thiếu ⇒ đệm ""
                listOf("1", "2", "3", "4")   // dư ⇒ cắt
            )
        )
        val out = GenUiSchemaValidator.validate(response(listOf(table)))!!
        val t = out.blocks[0] as GenUiBlock.Table
        assertEquals(listOf("1", "", ""), t.rows[0])
        assertEquals(listOf("1", "2", "3"), t.rows[1])
    }

    @Test fun dropsBlankRowsAndEmptyTable() {
        val table = GenUiBlock.Table("t", listOf("A"), listOf(listOf(""), listOf("  ")))
        assertNull(GenUiSchemaValidator.validate(response(listOf(table)))) // bảng rỗng ⇒ không còn block ⇒ null
    }

    @Test fun dropsUnsupportedAndBlankBlocks() {
        val blocks = listOf(
            GenUiBlock.Unsupported("u", "hologram"),
            GenUiBlock.Markdown("m", "   "),
            GenUiBlock.Markdown("ok", "giữ lại")
        )
        val out = GenUiSchemaValidator.validate(response(blocks))!!
        assertEquals(1, out.blocks.size)
        assertEquals("ok", out.blocks[0].id)
    }

    @Test fun allUnsupportedReturnsNull() {
        assertNull(GenUiSchemaValidator.validate(response(listOf(GenUiBlock.Unsupported("u", "x")))))
    }

    @Test fun capsTextLength() {
        val long = "a".repeat(GenUiSchemaValidator.MAX_TEXT + 500)
        val out = GenUiSchemaValidator.validate(response(listOf(GenUiBlock.Markdown("m", long))))!!
        assertEquals(GenUiSchemaValidator.MAX_TEXT, (out.blocks[0] as GenUiBlock.Markdown).text.length)
    }

    @Test fun limitsSuggestedQuestionsAndDropsBlank() {
        val suggested = listOf(
            GenUiSuggestedQuestion("A", "pa"),
            GenUiSuggestedQuestion("", "trống label"),
            GenUiSuggestedQuestion("B", "pb"),
            GenUiSuggestedQuestion("C", "pc"),
            GenUiSuggestedQuestion("D", "pd")
        )
        val out = GenUiSchemaValidator.validate(
            response(listOf(GenUiBlock.Markdown("m", "x")), suggested)
        )!!
        assertEquals(GenUiSchemaValidator.MAX_SUGGESTED, out.suggestedQuestions.size)
        assertEquals(listOf("A", "B", "C"), out.suggestedQuestions.map { it.label })
    }
}
