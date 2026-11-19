package com.aistudymentor.utils

import com.aistudymentor.utils.AnswerTextRules.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerTextRulesTest {

    @Test fun keepsKeywordBoldAndInlineCodeButCleansNoise() {
        val out = AnswerTextRules.clean("## Bối cảnh\n---\n- Nhật **đảo chính** Pháp\n* biến `x_1` giữ nguyên")
        assertEquals("**Bối cảnh**\n\n• Nhật **đảo chính** Pháp\n• biến `x_1` giữ nguyên", out)
    }

    @Test fun unwrapsStructuralLabelsSoStepsStillSplit() {
        val out = AnswerTextRules.clean("**Bước 1: Tính Δ**\nΔ = 1\n\n**Bước 2: Tìm x**\nx = 2\n\n**Kết luận:** x = 2")
        assertTrue(out.startsWith("Bước 1: Tính Δ\n"))
        assertTrue(out.contains("\nKết luận: x = 2"))
        val split = StepSplitter.split(out)
        assertEquals(2, split.steps.size)
        assertTrue(split.outro.startsWith("Kết luận"))
    }

    @Test fun classifiesSectionHeadings() {
        val lines = listOf(
            "I. Bối cảnh chung", "", "Đầu năm 1945, Nhật đảo chính Pháp.", "",
            "1. Nhật đảo chính Pháp (9/3/1945)", "• Đêm 9/3/1945, Nhật nổ súng.",
            "Tọa độ đỉnh:", "x = 2", "**Ý nghĩa lịch sử**", "1. x = 2 nên chọn."
        )
        assertEquals(
            listOf(Kind.HEADING, Kind.BLANK, Kind.TEXT, Kind.BLANK, Kind.HEADING, Kind.TEXT,
                Kind.HEADING, Kind.TEXT, Kind.HEADING, Kind.TEXT),
            AnswerTextRules.classify(lines)
        )
    }

    @Test fun standaloneShortLineIsHeadingButSentencesAndMathAreNot() {
        val lines = listOf("Bảng so sánh", "", "Mở rộng bản chất", "", "x = 2", "", "Vậy x = 2.", "", "Hết")
        assertEquals(
            listOf(Kind.HEADING, Kind.BLANK, Kind.HEADING, Kind.BLANK, Kind.TEXT, Kind.BLANK, Kind.TEXT, Kind.BLANK, Kind.TEXT),
            AnswerTextRules.classify(lines)
        )
    }

    @Test fun longSentenceEndingWithColonIsNotHeading() {
        val lines = listOf("Điện Biên là tỉnh đa dân tộc với 19 dân tộc cùng sinh sống:", "• Người Thái: 38%")
        assertEquals(listOf(Kind.TEXT, Kind.TEXT), AnswerTextRules.classify(lines))
    }

    @Test fun bulletLabelsAreDetected() {
        assertEquals("• Phía bắc và đông bắc:".length, AnswerTextRules.bulletLabelLength("• Phía bắc và đông bắc: giáp Lai Châu."))
        assertEquals(0, AnswerTextRules.bulletLabelLength("• Mật độ dân số khoảng 66 người/km² — thấp nhất: đúng"))
        assertEquals(0, AnswerTextRules.bulletLabelLength("• x = 2: nghiệm"))
        assertEquals(0, AnswerTextRules.bulletLabelLength("Vĩ độ: 20°"))
    }

    @Test fun tableBecomesItsOwnBlockSoSurroundingTextKeepsStyling() {
        val ex = AnswerMedia.extract("Ưu nhược:\n| Ưu | Nhược |\n| --- | --- |\n| Nhanh | Đắt |\n\nKết luận: tốt")
        assertEquals(listOf(AnswerMedia.Media.Table("| Ưu | Nhược |\n| --- | --- |\n| Nhanh | Đắt |")), ex.media)
        assertEquals(3, AnswerMedia.pieces(ex.text, ex.media).size)
        assertTrue(AnswerMedia.extract("a | b\n| không phải bảng |").media.isEmpty())
    }

    @Test fun codeBlockBecomesCardWithIndentationAndNoMathConversion() {
        val ex = AnswerMedia.extract("Ví dụ:\n```python\nfor i in range(3):\n    x_1 = i ** 2\n```\nXong.")
        assertEquals(listOf(AnswerMedia.Media.Code("python", "for i in range(3):\n    x_1 = i ** 2")), ex.media)
        assertFalse(ex.text.contains("```"))
        assertEquals(3, AnswerMedia.pieces(ex.text, ex.media).size)
    }
}
