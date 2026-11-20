package com.aistudymentor.usecase.progress

import com.aistudymentor.data.remote.dto.history.SubjectCountDto
import com.aistudymentor.data.remote.dto.progress.InsightDto
import com.aistudymentor.data.remote.dto.progress.ProgressSummaryDto
import com.aistudymentor.data.remote.integration.ai.AiAnswerDto
import com.aistudymentor.data.remote.integration.ai.AiQuestionDto
import com.aistudymentor.data.repository.IAiRepository
import com.aistudymentor.data.repository.IProgressRepository
import com.aistudymentor.utils.AppResult
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class GetInsightsUseCaseTest {
    private val now = Instant.parse("2026-11-15T17:00:00Z").toEpochMilli()
    private val clock = Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC)
    private val initial = ProgressSummaryDto(5, listOf(SubjectCountDto("MATH", 5)),
        3, 4, 1, 780000, emptyList())
    private val progress = FakeProgress(initial)
    private val ai = FakeAi()
    private fun useCase(online: Boolean = true) = GetInsightsUseCase(progress, ai, clock) { online }

    @Test fun readsFreshRoomSnapshotUsingTheSameVnPeriodAsStatistics(): Unit = runBlocking {
        val result = (useCase()(ProgressPeriod.WEEK) as AppResult.Success).data
        assertEquals(ProgressWindow.forPeriod(ProgressPeriod.WEEK, now), progress.window)
        assertEquals(Instant.parse("2026-11-15T17:00:00Z").toEpochMilli(), result.window.fromMillis)
        assertEquals(now, result.generatedAt)
        assertFalse(result.isStale(ProgressSummary(ProgressPeriod.WEEK, result.window, initial)))
        progress.statistics.value = initial.copy(totalQuestions = 6)
        val next = (useCase()(ProgressPeriod.WEEK) as AppResult.Success).data
        assertNotEquals(result.statisticsFingerprint, next.statisticsFingerprint)
        assertEquals(2, ai.calls)
    }

    @Test fun sendsActualFirstAttemptAccuracyAndRetakeTimeWithMeasurementLimits(): Unit = runBlocking {
        useCase()(ProgressPeriod.MONTH)
        val input = Json.parseToJsonElement(ai.input).jsonObject
        assertEquals("MONTH", input["period"]!!.jsonPrimitive.content)
        assertEquals(25.0, input["first_attempt_accuracy_percent"]!!.jsonPrimitive.double, 0.001)
        assertEquals(780000L, input["retake_quiz_duration_millis"]!!.jsonPrimitive.long)
        assertEquals(0L, input["saved_answer_visible_review_duration_millis"]!!.jsonPrimitive.long)
        assertTrue(input["measurement_notes"]!!.jsonPrimitive.content.contains("chỉ có từ bản F31"))
        assertEquals(3, input["completed_attempts_including_retakes"]!!.jsonPrimitive.int)
        val notes = input["measurement_notes"]!!.jsonPrimitive.content
        assertTrue(notes.contains("KHÔNG phải thời gian đọc"))
        assertTrue(notes.contains("Không có số liệu kỳ trước"))
        assertFalse(input.containsKey("messages"))
        assertFalse(input.containsKey("user_uid"))
        assertFalse(input.containsKey("xp"))
    }

    @Test fun readingTimeAndRetakeTimeHaveSeparateValuesAndInvalidateCachedInsight(): Unit = runBlocking {
        val before = (useCase()(ProgressPeriod.ALL) as AppResult.Success).data
        progress.statistics.value = initial.copy(answerReviewTimeMillis = 45000)
        val after = (useCase()(ProgressPeriod.ALL) as AppResult.Success).data
        val input = Json.parseToJsonElement(ai.input).jsonObject
        assertEquals(45000L, input["saved_answer_visible_review_duration_millis"]!!.jsonPrimitive.long)
        assertEquals(780000L, input["retake_quiz_duration_millis"]!!.jsonPrimitive.long)
        assertNotEquals(before.statisticsFingerprint, after.statisticsFingerprint)
        assertFalse(input.containsKey("message_uid"))
    }

    @Test fun missingAnswersAreUnknownAccuracyAndAllTimeIsUnbounded(): Unit = runBlocking {
        progress.statistics.value = initial.copy(totalAnswers = 0, correctAnswers = 0)
        useCase()(ProgressPeriod.ALL)
        val input = Json.parseToJsonElement(ai.input).jsonObject
        assertEquals(JsonNull, input["first_attempt_accuracy_percent"])
        assertEquals(JsonNull, input["from_epoch_millis_inclusive"])
        assertEquals(JsonNull, input["until_epoch_millis_exclusive"])
        assertEquals(ProgressWindow(null, null), progress.window)
    }

    @Test fun emptyDataAndOfflineNeverCallAi(): Unit = runBlocking {
        progress.statistics.value = initial.copy(totalQuestions = 0, completedAttempts = 0,
            totalAnswers = 0, correctAnswers = 0, reviewTimeMillis = 0, subjectCounts = emptyList())
        assertEquals("NO_DATA", (useCase()(ProgressPeriod.WEEK) as AppResult.Error).code)
        progress.statistics.value = initial
        assertEquals("NETWORK", (useCase(false)(ProgressPeriod.WEEK) as AppResult.Error).code)
        assertEquals(0, ai.calls)
    }

    @Test fun preservesAiErrorsAndReadFailureDoesNotInventNumbers(): Unit = runBlocking {
        for (code in listOf("NETWORK", "QUOTA_EXCEEDED", "AI_UNAVAILABLE")) {
            val failure = AppResult.Error(code, "Lỗi thử", 429)
            ai.result = failure
            assertEquals(failure, useCase()(ProgressPeriod.WEEK))
        }
        progress.failure = IllegalStateException("Room unavailable")
        assertEquals("UNKNOWN", (useCase()(ProgressPeriod.WEEK) as AppResult.Error).code)
        assertEquals(3, ai.calls)
    }

    @Test fun cancellationPropagatesFromRoomAndAi(): Unit = runBlocking {
        progress.failure = CancellationException("cancel read")
        try { useCase()(ProgressPeriod.WEEK); fail("Không được nuốt cancellation") }
        catch (_: CancellationException) { assertEquals(0, ai.calls) }
        progress.failure = null
        ai.failure = CancellationException("cancel AI")
        try { useCase()(ProgressPeriod.WEEK); fail("Không được nuốt cancellation") }
        catch (_: CancellationException) { assertEquals(1, ai.calls) }
    }

    @Test fun normalizesOutputAndRejectsEmptyOrOversizedResponse(): Unit = runBlocking {
        ai.result = AppResult.Success(InsightDto("  Tổng quan  ", listOf(" Tốt ", "", "Tốt"),
            listOf(" Chủ đề A "), listOf(" Ôn thêm ")))
        val report = (useCase()(ProgressPeriod.WEEK) as AppResult.Success).data
        assertEquals("Tổng quan", report.content.summary)
        assertEquals(listOf("Tốt"), report.content.strengths)
        assertEquals("Chủ đề A", report.suggestedTopic)
        ai.result = AppResult.Success(InsightDto(" "))
        assertEquals("AI_UNAVAILABLE", (useCase()(ProgressPeriod.WEEK) as AppResult.Error).code)
        ai.result = AppResult.Success(InsightDto("x".repeat(16001)))
        assertTrue(useCase()(ProgressPeriod.WEEK) is AppResult.Error)
    }

    @Test fun boundsPromptForLongHistoryAndDoesNotChangeTotals(): Unit = runBlocking {
        progress.statistics.value = initial.copy(totalQuestions = 999,
            subjectCounts = (1..20).map { SubjectCountDto("Môn $it", it.toLong()) },
            dailyActivity = (1..60).map {
                ProgressSummaryDto.DailyActivityDto(java.time.LocalDate.of(2026, 1, 1).plusDays(it.toLong()).toString(), 1, 1, 1, 0)
            })
        useCase()(ProgressPeriod.ALL)
        val input = Json.parseToJsonElement(ai.input).jsonObject
        assertEquals(999, input["total_user_questions_including_pending_or_failed"]!!.jsonPrimitive.int)
        assertEquals(20, input["subject_group_count"]!!.jsonPrimitive.int)
        assertEquals(10, input["top_subjects"]!!.jsonArray.size)
        assertEquals(31, input["last_up_to_31_active_days"]!!.jsonArray.size)
    }

    @Test fun previousMetricsAndXpAreExplicitAndPriorChangesInvalidateInsight() {
        val baseline = com.aistudymentor.data.remote.dto.progress.ProgressBaselineDto(2,4,2,20,true)
        val window = ProgressWindow.forPeriod(ProgressPeriod.WEEK, now)
        val snapshot = ProgressSummary(ProgressPeriod.WEEK, window,
            initial.copy(totalXp = 50, previousPeriod = baseline))
        val input = Json.parseToJsonElement(useCase().buildInput(snapshot)).jsonObject
        assertEquals(50L, input["xp_earned_in_period"]!!.jsonPrimitive.long)
        assertEquals(20L, input["previous_period"]!!.jsonObject["xp_earned"]!!.jsonPrimitive.long)
        val notes = input["measurement_notes"]!!.jsonPrimitive.content
        assertTrue(notes.contains("toàn bộ kỳ lịch trước"))
        assertTrue(notes.contains("Không so sánh thời gian đọc F31"))
        assertNotEquals(ProgressInsight.fingerprint(snapshot), ProgressInsight.fingerprint(
            snapshot.copy(statistics = snapshot.statistics.copy(previousPeriod = baseline.copy(totalXp = 21)))))
        val unavailable = snapshot.copy(statistics = snapshot.statistics.copy(
            previousPeriod = baseline.copy(hasActivity = false)))
        assertEquals(JsonNull, Json.parseToJsonElement(useCase().buildInput(unavailable))
            .jsonObject["previous_period"])
    }

    @Test fun previousPeriodAloneDoesNotTriggerAiForAnEmptyCurrentPeriod(): Unit = runBlocking {
        progress.statistics.value = ProgressSummaryDto(0, emptyList(), 0, 0, 0, 0, emptyList(),
            previousPeriod = com.aistudymentor.data.remote.dto.progress.ProgressBaselineDto(3, 4, 2, 12, true))
        assertEquals("NO_DATA", (useCase()(ProgressPeriod.WEEK) as AppResult.Error).code)
        assertEquals(0, ai.calls)
    }

    private class FakeProgress(initial: ProgressSummaryDto) : IProgressRepository {
        val statistics = MutableStateFlow(initial)
        var failure: Exception? = null
        var window: ProgressWindow? = null
        override fun observeSummary(fromMillis: Long?, untilMillis: Long?): Flow<ProgressSummaryDto> = flow {
            window = ProgressWindow(fromMillis, untilMillis)
            failure?.let { throw it }
            emitAll(statistics)
        }
    }

    private class FakeAi : IAiRepository {
        var result: AppResult<InsightDto> = AppResult.Success(InsightDto("Tổng quan", recommendations = listOf("Ôn tập")))
        var failure: Exception? = null
        var calls = 0
        var input = ""
        override suspend fun insight(statsSummary: String): AppResult<InsightDto> {
            calls++; input = statsSummary
            failure?.let { throw it }
            return result
        }
        override suspend fun ask(
            question: String,
            attachmentPath: String?,
            conversationSummary: String?,
            styleOverride: String?,
            onDelta: (suspend (String) -> Unit)?,
            onRestart: (suspend () -> Unit)?,
            answerPolicyNote: String?,
            useContentModel: Boolean
        ): AppResult<AiAnswerDto> = error("Không hỏi bài")
        override suspend fun extractText(attachmentPath: String): AppResult<String> = error("Không đọc tệp")
        override suspend fun suggestTitle(transcript: String): AppResult<String> = error("Không đặt tên")
        override suspend fun suggestPracticeFocus(transcript: String): AppResult<List<String>> = error("Không gợi ý")
        override suspend fun improve(originalAnswer: String, instruction: String): AppResult<String> = error("Không improve")
        override suspend fun generateQuestions(feature: String, topic: String, questionType: String, difficulty: String, count: Int, context: String?): AppResult<List<AiQuestionDto>> = error("Không tạo game")
        override suspend fun generateQuestions(topic: String, questionTypes: List<String>, difficulty: String, count: Int, contextSummary: String?, isPractice: Boolean): AppResult<List<AiQuestionDto>> = error("Không tạo game")
        override suspend fun recognizeText(imagePath: String, ocr: com.aistudymentor.utils.TranslateLanguage.Ocr): String = error("Không OCR")
        override suspend fun translateText(text: String, from: com.aistudymentor.utils.TranslateLanguage, to: com.aistudymentor.utils.TranslateLanguage): AppResult<com.aistudymentor.data.repository.TranslationOutput> = error("Không dịch")
        override suspend fun translateImage(imagePath: String, from: com.aistudymentor.utils.TranslateLanguage, to: com.aistudymentor.utils.TranslateLanguage): AppResult<com.aistudymentor.data.repository.TranslationOutput> = error("Không dịch ảnh")
        override suspend fun getChatQuotaStatus(): Pair<Int, Int> = error("Repository AI quản lý quota")
    }
}
