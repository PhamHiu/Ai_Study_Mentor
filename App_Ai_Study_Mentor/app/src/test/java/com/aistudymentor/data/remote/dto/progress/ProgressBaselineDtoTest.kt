package com.aistudymentor.data.remote.dto.progress

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressBaselineDtoTest {
    private val empty = ProgressSummaryDto(
        totalQuestions = 0, subjectCounts = emptyList(), completedAttempts = 0,
        totalAnswers = 0, correctAnswers = 0, reviewTimeMillis = 0,
        dailyActivity = emptyList()
    )

    @Test fun readingSavedAnswerAloneCountsAsPeriodActivity() {
        assertTrue(ProgressBaselineDto.from(empty.copy(answerReviewTimeMillis = 60_000)).hasActivity)
    }

    @Test fun emptyPeriodDoesNotCountAsActivity() {
        assertFalse(ProgressBaselineDto.from(empty).hasActivity)
    }
}
