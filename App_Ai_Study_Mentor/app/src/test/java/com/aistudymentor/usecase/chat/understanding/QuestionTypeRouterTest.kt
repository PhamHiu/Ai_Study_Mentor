package com.aistudymentor.usecase.chat.understanding

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionTypeRouterTest {
    private val router = QuestionTypeRouter()

    @Test fun definitionQuestion() {
        val result = router.classify("Quang hợp là gì?")
        assertTrue(QuestionIntent.DEFINITION in result.intents)
    }

    @Test fun calculationQuestion() {
        val result = router.classify("Tính 1,5 + 2")
        assertTrue(QuestionIntent.CALCULATION in result.intents)
    }

    @Test fun decimalCommaKeptAsMathExpression() {
        val result = router.classify("Tính 1,5 × 4")
        assertTrue(QuestionIntent.CALCULATION in result.intents)
        assertTrue(result.hasMathExpression)
    }

    @Test fun causalMathIsNotAutomaticallyCalculation() {
        val result = router.classify("Tại sao 1+1=2?")
        assertTrue(QuestionIntent.CAUSAL in result.intents)
        assertFalse(QuestionIntent.CALCULATION in result.intents)
    }

    @Test fun nationalDayIsNotMath() {
        val result = router.classify("Ngày 2/9 có ý nghĩa gì?")
        assertFalse(result.hasMathExpression)
    }

    @Test fun formulaQuestionIsNotCalculation() {
        val result = router.classify("Công thức tính diện tích hình tròn là gì?")
        assertTrue(QuestionIntent.FORMULA in result.intents)
        assertFalse(QuestionIntent.CALCULATION in result.intents)
    }

    @Test fun followUpNeedsContext() {
        val yes = router.classify("Giải thích lại bước 2", hasPreviousContext = true)
        val no = router.classify("Giải thích lại bước 2", hasPreviousContext = false)
        assertTrue(QuestionIntent.FOLLOW_UP in yes.intents)
        assertFalse(QuestionIntent.FOLLOW_UP in no.intents)
    }

    @Test fun definitionAndCalculationMultiLabel() {
        val result = router.classify("Định nghĩa đạo hàm rồi tính đạo hàm x²")
        assertTrue(QuestionIntent.DEFINITION in result.intents)
        assertTrue(QuestionIntent.CALCULATION in result.intents)
    }

    @Test fun ambiguousFallsBackToGeneral() {
        val result = router.classify("Nói thêm đi")
        assertTrue(QuestionIntent.GENERAL in result.intents)
        assertTrue(result.isAmbiguous)
    }
}
