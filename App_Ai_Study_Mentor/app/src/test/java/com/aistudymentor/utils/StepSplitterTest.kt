package com.aistudymentor.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StepSplitterTest {

    private val linearEquation = """
        Đề bài 3x − 7 = 14 là phương trình bậc nhất một ẩn.
        Hướng giải: chuyển vế rồi chia cho hệ số của x.

        Bước 1: Chuyển −7 sang vế phải
        Chuyển vế thì đổi dấu: −7 thành +7.
        3x − 7 = 14
        ⇔ 3x = 14 + 7
        ⇔ 3x = 21

        Bước 2: Chia hai vế cho 3
        3x = 21
        ⇔ x = 21 ÷ 3
        ⇔ x = 7

        Kết luận: x = 7
        Thử lại: 3 × 7 − 7 = 14 ✓
    """.trimIndent()

    @Test
    fun multiLineBodiesStayInsideTheirStep() {
        val r = StepSplitter.split(linearEquation)
        assertEquals(2, r.steps.size)
        assertEquals("Chuyển −7 sang vế phải", r.steps[0].title)
        assertEquals("Chuyển vế thì đổi dấu: −7 thành +7.\n3x − 7 = 14\n⇔ 3x = 14 + 7\n⇔ 3x = 21", r.steps[0].body)
        assertEquals("3x = 21\n⇔ x = 21 ÷ 3\n⇔ x = 7", r.steps[1].body)
        assertTrue(r.intro.startsWith("Đề bài 3x − 7 = 14"))
        assertEquals("Kết luận: x = 7\nThử lại: 3 × 7 − 7 = 14 ✓", r.outro)
    }

    @Test
    fun bulletOverviewIsNotCountedAsSteps() {
        val text = """
            Tổng quan:
            • Bước 1: Chuyển vế
            • Bước 2: Thu gọn
            • Bước 3: Chia hệ số
            • Bước 4: Kiểm tra
            Bước 1: Chuyển vế
            3x = 21
            Bước 2: Chia hệ số
            x = 7
        """.trimIndent()
        assertEquals(2, StepSplitter.split(text).steps.size)
    }

    @Test
    fun outOfOrderStepReferenceIsBodyText() {
        val text = "Bước 1: A\nx = 1\nBước 2: B\nBước 1: nhắc lại x = 1\ny = 2"
        val r = StepSplitter.split(text)
        assertEquals(2, r.steps.size)
        assertEquals("Bước 1: nhắc lại x = 1\ny = 2", r.steps[1].body)
    }

    @Test
    fun boldHeadersAreRecognised() {
        val r = StepSplitter.split("**Bước 1:** Tính Δ\nΔ = 9\n**Bước 2:** Tính nghiệm\nx₁ = 2")
        assertEquals(listOf("Tính Δ", "Tính nghiệm"), r.steps.map { it.title })
    }

    @Test
    fun textWithoutStepsIsAllIntro() {
        val r = StepSplitter.split("Ngữ văn không chia bước.\nKết luận: hay.")
        assertTrue(r.steps.isEmpty())
        assertEquals("Ngữ văn không chia bước.\nKết luận: hay.", r.intro)
    }

    @Test
    fun displayTextEndsTitleWithColon() {
        val step = StepSplitter.Step(1, "Chia hai vế cho 3.", "x = 7")
        assertEquals("Chia hai vế cho 3:\nx = 7", step.displayText())
    }

    @Test
    fun tightenRemovesBlankLinesInsideAFormulaBlockButKeepsGapsBetweenSteps() {
        val loose = "Bước 1: Tính Δ\n\nCông thức biệt thức:\n\nΔ = b² − 4ac\n\n⇔ Δ = 9\n\n\n\nBước 2: Tính nghiệm\nx₁ = 2"
        assertEquals(
            "Bước 1: Tính Δ\n\nCông thức biệt thức:\nΔ = b² − 4ac\n⇔ Δ = 9\n\nBước 2: Tính nghiệm\nx₁ = 2",
            StepSplitter.tightenMathSpacing(loose)
        )
    }

    @Test
    fun streamingCutKeepsOnlyFirstStep() {
        val cut = StepSplitter.cutBeforeSecondStep(linearEquation)
        assertTrue(cut.contains("⇔ 3x = 21"))
        assertTrue(!cut.contains("Chia hai vế"))
        assertEquals("Bước 1: x", StepSplitter.cutBeforeSecondStep("Bước 1: x"))
    }
}
