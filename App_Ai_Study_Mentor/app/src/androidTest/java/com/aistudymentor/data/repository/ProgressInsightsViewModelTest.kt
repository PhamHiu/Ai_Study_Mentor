package com.aistudymentor.data.repository

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.remote.dto.progress.InsightDto
import com.aistudymentor.data.remote.dto.progress.ProgressSummaryDto
import com.aistudymentor.data.remote.integration.ai.AiAnswerDto
import com.aistudymentor.data.remote.integration.ai.AiQuestionDto
import com.aistudymentor.ui.progress.InsightPanelState
import com.aistudymentor.ui.progress.ProgressViewModel
import com.aistudymentor.usecase.progress.*
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test

/** Kiểm tra lifecycle/concurrency với Main dispatcher Android thật; không gọi mạng. */
class ProgressInsightsViewModelTest {
    private val clock = Clock.fixed(Instant.parse("2026-11-16T05:00:00Z"), ZoneOffset.UTC)
    private val original = ProgressSummaryDto(5, emptyList(), 3, 4, 1, 780000, emptyList())
    private val progress = FakeProgress(original)
    private val ai = FakeAi()

    @Test fun onlyExplicitClickCallsAiAndDoubleTapSharesOneRequest(): Unit = runBlocking {
        val gate = CompletableDeferred<Unit>()
        ai.respond = { gate.await(); AppResult.Success(InsightDto("Nhận xét")) }
        val vm = vm()
        val collector = launch { vm.insightState.collect() }
        try {
            awaitPanel(vm) { it.canGenerate }
            assertEquals(0, ai.calls)
            withContext(Dispatchers.Main) { vm.generateInsight(); vm.generateInsight() }
            awaitPanel(vm) { it.loading }
            assertEquals(1, ai.calls)
            gate.complete(Unit)
            awaitPanel(vm) { it.report != null && !it.loading }
            assertEquals(1, ai.calls)
            progress.statistics.value = original.copy(totalQuestions = 6)
            assertTrue(awaitPanel(vm) { it.stale }.stale)
            assertEquals(1, ai.calls) // cập nhật Room không tự gọi AI
        } finally { gate.complete(Unit); dispose(vm, collector) }
    }

    @Test fun changingPeriodCancelsLateResponseAndDoesNotApplyItToNewPeriod(): Unit = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val entered = CompletableDeferred<Unit>()
        val oldReturned = CompletableDeferred<Unit>()
        ai.respond = { input ->
            if (input.contains("\"period\":\"WEEK\"")) {
                entered.complete(Unit)
                withContext(NonCancellable) { gate.await() } // mô phỏng provider bỏ qua cancel
                oldReturned.complete(Unit)
                AppResult.Success(InsightDto("Nhận xét tuần cũ"))
            } else AppResult.Success(InsightDto("Nhận xét tháng"))
        }
        val vm = vm()
        val collector = launch { vm.insightState.collect() }
        try {
            awaitPanel(vm) { it.canGenerate }
            withContext(Dispatchers.Main) { vm.generateInsight() }
            withTimeout(5000) { entered.await() }
            withContext(Dispatchers.Main) { vm.selectPeriod(ProgressPeriod.MONTH) }
            withTimeout(5000) { vm.uiState.first { it is UiState.Success && it.data.period == ProgressPeriod.MONTH } }
            awaitPanel(vm) { it.canGenerate && !it.loading }
            withContext(Dispatchers.Main) { vm.generateInsight() }
            assertEquals("Nhận xét tháng", awaitPanel(vm) { it.report?.period == ProgressPeriod.MONTH }.report!!.content.summary)
            gate.complete(Unit)
            withTimeout(5000) { oldReturned.await() }
            withContext(Dispatchers.Main) { yield() }
            assertEquals("Nhận xét tháng", vm.insightState.value.report!!.content.summary)
            assertEquals(2, ai.calls)
        } finally { gate.complete(Unit); dispose(vm, collector) }
    }

    @Test fun restoresReportWithoutAiAndOfflineErrorKeepsStatsAndExistingReport(): Unit = runBlocking {
        val saved = SavedStateHandle()
        var model = vm(saved)
        var collector = launch { model.insightState.collect() }
        try {
            awaitPanel(model) { it.canGenerate }
            withContext(Dispatchers.Main) { model.generateInsight() }
            val report = awaitPanel(model) { it.report != null }.report!!
            val serialized = saved.get<String>("progress_insight_v1")!!
            dispose(model, collector)
            model = vm(SavedStateHandle(mapOf("progress_insight_v1" to serialized)), online = false)
            collector = launch { model.insightState.collect() }
            assertEquals(report, awaitPanel(model) { it.report != null }.report)
            assertEquals(1, ai.calls)
            withContext(Dispatchers.Main) { model.generateInsight() }
            val offline = awaitPanel(model) { it.error?.code == "NETWORK" }
            assertEquals(report, offline.report)
            assertTrue(model.uiState.value is UiState.Success)
            assertEquals(1, ai.calls)
        } finally { dispose(model, collector) }
    }

    @Test fun dataChangedDuringRequestMarksResponseStaleInsteadOfPretendingCurrent(): Unit = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val entered = CompletableDeferred<Unit>()
        ai.respond = { entered.complete(Unit); gate.await(); AppResult.Success(InsightDto("Theo số liệu cũ")) }
        val vm = vm()
        val collector = launch { vm.insightState.collect() }
        try {
            awaitPanel(vm) { it.canGenerate }
            withContext(Dispatchers.Main) { vm.generateInsight() }
            withTimeout(5000) { entered.await() }
            progress.statistics.value = original.copy(totalQuestions = 9)
            withTimeout(5000) { vm.uiState.first { it is UiState.Success && it.data.statistics.totalQuestions == 9L } }
            gate.complete(Unit)
            assertTrue(awaitPanel(vm) { it.report != null && it.stale }.stale)
            assertEquals(1, ai.calls)
        } finally { gate.complete(Unit); dispose(vm, collector) }
    }

    @Test fun failedRequestCanRetryAndDoesNotReplaceStatisticsWithError(): Unit = runBlocking {
        ai.respond = { if (ai.calls == 1) AppResult.Error("QUOTA_EXCEEDED", "Hết lượt")
            else AppResult.Success(InsightDto("Nhận xét sau khi thử lại")) }
        val vm = vm()
        val collector = launch { vm.insightState.collect() }
        try {
            awaitPanel(vm) { it.canGenerate }
            withContext(Dispatchers.Main) { vm.generateInsight() }
            assertEquals("QUOTA_EXCEEDED", awaitPanel(vm) { it.error != null && it.canGenerate }.error!!.code)
            assertEquals(original, (vm.uiState.value as UiState.Success).data.statistics)
            withContext(Dispatchers.Main) { vm.generateInsight() }
            val recovered = awaitPanel(vm) { it.report != null && !it.loading }
            assertNull(recovered.error)
            assertEquals(2, ai.calls)
        } finally { dispose(vm, collector) }
    }

    @Test fun emptyPeriodAndInvalidSavedReportNeverTriggerAi(): Unit = runBlocking {
        progress.statistics.value = ProgressSummaryDto(0, emptyList(), 0, 0, 0, 0, emptyList())
        val vm = vm(SavedStateHandle(mapOf("progress_insight_v1" to "{invalid-json")))
        val collector = launch { vm.insightState.collect() }
        try {
            withTimeout(5000) { vm.uiState.first { it is UiState.Success } }
            withContext(Dispatchers.Main) { vm.generateInsight() }
            assertNull(vm.insightState.value.report)
            assertFalse(vm.insightState.value.canGenerate)
            assertEquals(0, ai.calls)
        } finally { dispose(vm, collector) }
    }

    private suspend fun vm(saved: SavedStateHandle = SavedStateHandle(), online: Boolean = true) =
        withContext(Dispatchers.Main) {
            ProgressViewModel(saved, GetProgressSummaryUseCase(progress, clock),
                GetInsightsUseCase(progress, ai, clock) { online })
        }
    private suspend fun awaitPanel(vm: ProgressViewModel, predicate: (InsightPanelState) -> Boolean) =
        withTimeout(5000) { vm.insightState.first(predicate) }
    private suspend fun dispose(vm: ProgressViewModel, collector: Job) {
        collector.cancelAndJoin()
        withContext(Dispatchers.Main) { vm.viewModelScope.cancel() }
    }

    private class FakeProgress(initial: ProgressSummaryDto) : IProgressRepository {
        val statistics = MutableStateFlow(initial)
        override fun observeSummary(fromMillis: Long?, untilMillis: Long?) = statistics
    }
    private class FakeAi : IAiRepository {
        var calls = 0
        var respond: suspend (String) -> AppResult<InsightDto> = { AppResult.Success(InsightDto("Nhận xét")) }
        override suspend fun insight(statsSummary: String): AppResult<InsightDto> { calls++; return respond(statsSummary) }
        override suspend fun ask(question: String, attachmentPath: String?, conversationSummary: String?, styleOverride: String?, onDelta: (suspend (String) -> Unit)?, onRestart: (suspend () -> Unit)?, answerPolicyNote: String?, useContentModel: Boolean): AppResult<AiAnswerDto> = error("Không hỏi bài")
        override suspend fun suggestTitle(transcript: String): AppResult<String> = error("Không đặt tên")
        override suspend fun suggestPracticeFocus(transcript: String): AppResult<List<String>> = error("Không gợi ý")
        override suspend fun recognizeText(imagePath: String, ocr: com.aistudymentor.utils.TranslateLanguage.Ocr): String = error("Không OCR")
        override suspend fun translateText(text: String, from: com.aistudymentor.utils.TranslateLanguage, to: com.aistudymentor.utils.TranslateLanguage): AppResult<TranslationOutput> = error("Không dịch")
        override suspend fun translateImage(imagePath: String, from: com.aistudymentor.utils.TranslateLanguage, to: com.aistudymentor.utils.TranslateLanguage): AppResult<TranslationOutput> = error("Không dịch ảnh")
        override suspend fun extractText(attachmentPath: String): AppResult<String> = error("Không đọc tệp")
        override suspend fun improve(originalAnswer: String, instruction: String): AppResult<String> = error("Không improve")
        override suspend fun generateQuestions(feature: String, topic: String, questionType: String, difficulty: String, count: Int, context: String?): AppResult<List<AiQuestionDto>> = error("Không tạo game")
        override suspend fun generateQuestions(topic: String, questionTypes: List<String>, difficulty: String, count: Int, contextSummary: String?, isPractice: Boolean): AppResult<List<AiQuestionDto>> = error("Không tạo game")
        override suspend fun getChatQuotaStatus(): Pair<Int, Int> = error("AI repo quản lý quota")
    }
}
