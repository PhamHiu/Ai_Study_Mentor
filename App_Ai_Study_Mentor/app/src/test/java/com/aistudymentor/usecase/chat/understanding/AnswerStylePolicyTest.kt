package com.aistudymentor.usecase.chat.understanding

import com.aistudymentor.utils.AppConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerStylePolicyTest {
    private val router = QuestionTypeRouter()
    private val policy = AnswerStylePolicy()

    private fun route(vararg intents: QuestionIntent, math: Boolean = false, fresh: Boolean = false) =
        QuestionRoute(intents.toSet(), hasMathExpression = math, needsFreshLookup = fresh, isAmbiguous = false)

    @Test fun calculationDefaultsToStepByStep() {
        val p = policy.choose("Tính diện tích", route(QuestionIntent.CALCULATION), null, null)
        assertEquals(AppConstants.ExplanationStyle.STEP_BY_STEP, p.explanationStyle)
    }

    @Test fun definitionDefaultsToConcise() {
        val p = policy.choose("Quang hợp là gì?", route(QuestionIntent.DEFINITION), null, null)
        assertEquals(AppConstants.ExplanationStyle.CONCISE, p.explanationStyle)
    }

    @Test fun explicitShortInTextWinsOverCalculationStyle() {
        val p = policy.choose("Chỉ cần đáp án, giải phương trình x+1=2", route(QuestionIntent.CALCULATION), null, null)
        assertEquals(AppConstants.ExplanationStyle.CONCISE, p.explanationStyle)
    }

    @Test fun uiStyleKeptWhenNoExplicitTextRequest() {
        val p = policy.choose(
            "Quang hợp là gì?",
            route(QuestionIntent.DEFINITION),
            explicitUiStyle = AppConstants.ExplanationStyle.EXAMPLE,
            profileStyle = null
        )
        assertEquals(AppConstants.ExplanationStyle.EXAMPLE, p.explanationStyle)
    }

    @Test fun multiLabelKeepsBothTasksInNote() {
        val p = policy.choose(
            "Định nghĩa đạo hàm rồi tính đạo hàm x²",
            route(QuestionIntent.DEFINITION, QuestionIntent.CALCULATION),
            null, null
        )
        assertTrue(p.promptNote.contains("định nghĩa lẫn phép tính"))
    }

    @Test fun nationalDayDoesNotTriggerMathVerification() {
        val r = router.classify("Ngày 2/9 có ý nghĩa gì?")
        val p = policy.choose("Ngày 2/9 có ý nghĩa gì?", r, null, null)
        assertFalse(p.shouldVerifyMath)
    }

    @Test fun freshLookupFlaggedButNeverFabricated() {
        val r = router.classify("Hôm nay ai đang dẫn đầu giải?")
        val p = policy.choose("Hôm nay ai đang dẫn đầu giải?", r, null, null)
        assertTrue(p.requiresFreshLookup)
    }
}
