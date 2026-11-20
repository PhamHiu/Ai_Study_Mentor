package com.aistudymentor.ui.game

import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.local.entity.QuizAnswerEntity
import com.aistudymentor.usecase.game.AnswerQuestionUseCase
import com.aistudymentor.usecase.game.GetQuizUseCase
import com.aistudymentor.usecase.game.QuizContent
import com.aistudymentor.usecase.game.StartQuizUseCase
import com.aistudymentor.usecase.game.SubmitQuizUseCase
import com.aistudymentor.usecase.game.ToggleNeedRememberUseCase
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Trạng thái màn làm bài. */
data class QuizPlayUi(
    val content: QuizContent,
    val attemptLocalId: Long,
    /** Câu trả lời đã lưu, theo `question.localId`. */
    val answers: Map<Long, QuizAnswerEntity>,
    /** Câu đang hiển thị (0 …). */
    val index: Int,
    /** Exam: câu được đánh dấu "Xem lại" (chỉ giữ trên màn hình). */
    val flagged: Set<Long> = emptySet(),
    /** Exam: số giây còn lại; `null` với bài không giờ. */
    val remainingSeconds: Long? = null,
    val submitting: Boolean = false
) {
    val questions: List<QuestionEntity> get() = content.questions
    val question: QuestionEntity get() = questions[index]
    val currentAnswer: QuizAnswerEntity? get() = answers[question.localId]?.takeIf { it.selectedAnswer != null }
    val isTimed: Boolean get() = content.isTimed
    val isLast: Boolean get() = index == questions.lastIndex

    /** Standard / Practice: câu đã trả lời ⇒ hiện đúng / sai + giải thích. Exam: giữ kín tới khi nộp. */
    val revealed: Boolean get() = !isTimed && currentAnswer != null

    fun isAnswered(question: QuestionEntity): Boolean = answers[question.localId]?.selectedAnswer != null
    val answeredCount: Int get() = questions.count { isAnswered(it) }
    val score: Double get() = questions.sumOf { answers[it.localId]?.pointsEarned ?: 0.0 }
}

/** Sự kiện 1 lần cho Fragment. */
sealed interface QuizPlayEvent {
    data class ShowResult(val attemptLocalId: Long) : QuizPlayEvent
    data class ConfirmSubmit(val unanswered: Int, val remainingSeconds: Long?) : QuizPlayEvent
    data class Message(val text: String) : QuizPlayEvent
}

/**
 * [Bước 8 — ViewModel] Làm bài 1 màn (F24–F27; prototype "Làm bài" + "Bài kiểm tra Exam").
 *
 * - Standard / Practice: trả lời ⇒ chấm ngay ⇒ hiện đúng / sai + giải thích. Chuyển câu / nộp bài giống Exam:
 *   thanh "Đã làm x/y" (popup bảng số câu) + nút dưới Câu trước · Câu sau · Nộp bài (còn câu bỏ trống ⇒ hỏi xác nhận).
 * - Exam (có giờ): chọn đáp án tự lưu (sửa được), bảng số câu để nhảy câu, cờ "Xem lại", đồng hồ đếm ngược,
 *   hết giờ tự nộp; nộp khi còn câu bỏ trống ⇒ hỏi xác nhận. Đáp án hiện ở màn Kết quả.
 * - Thoát giữa chừng: lượt làm vẫn `IN_PROGRESS` trong Room ⇒ mở lại là làm tiếp đúng câu đang dở.
 */
@HiltViewModel
class QuizPlayViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val getQuizUseCase: GetQuizUseCase,
    private val startQuizUseCase: StartQuizUseCase,
    private val answerQuestionUseCase: AnswerQuestionUseCase,
    private val submitQuizUseCase: SubmitQuizUseCase,
    private val toggleNeedRememberUseCase: ToggleNeedRememberUseCase
) : ViewModel() {

    private val quizLocalId: Long = savedStateHandle[AppConstants.NavArgs.QUIZ_ID] ?: 0L

    private val _uiState = MutableStateFlow<UiState<QuizPlayUi>>(UiState.Loading)
    val uiState: StateFlow<UiState<QuizPlayUi>> = _uiState.asStateFlow()

    private val _events = Channel<QuizPlayEvent>(Channel.BUFFERED)
    val events: Flow<QuizPlayEvent> = _events.receiveAsFlow()

    private var timerJob: Job? = null
    /** Câu đang được lưu ⇒ bỏ qua lần bấm thứ 2 (bấm nhanh 2 lựa chọn không ghi đè nhau). */
    private var savingQuestion: Long? = null
    private var submitted = false
    /** Exam: chữ đang gõ ở câu hiện tại (chưa lưu, không còn nút "Lưu câu trả lời") ⇒ hết giờ thì lưu trước khi tự nộp. */
    private var pendingDraft: String? = null

    init { load() }

    fun load() {
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            val content = when (val result = getQuizUseCase(quizLocalId)) {
                is AppResult.Success -> result.data
                is AppResult.Error -> { _uiState.value = UiState.Error(result.message); return@launch }
            }
            val started = when (val result = startQuizUseCase(quizLocalId)) {
                is AppResult.Success -> result.data
                is AppResult.Error -> { _uiState.value = UiState.Error(result.message); return@launch }
            }
            val answers = started.answers.associateBy { it.questionLocalId }
            // Làm tiếp từ câu đầu tiên chưa trả lời (hết câu ⇒ đứng ở câu cuối)
            val firstOpen = content.questions.indexOfFirst { answers[it.localId]?.selectedAnswer == null }
            _uiState.value = UiState.Success(
                QuizPlayUi(
                    content = content,
                    attemptLocalId = started.attempt.localId,
                    answers = answers,
                    index = if (firstOpen >= 0) firstOpen else content.questions.lastIndex
                )
            )
            if (started.resumed && answers.isNotEmpty()) _events.send(QuizPlayEvent.Message(MSG_RESUMED))
            content.quiz.timeLimitMinutes?.let { startTimer(started.attempt.startedAt + it * 60_000L) }
        }
    }

    // ── Trả lời ──

    /** Bấm 1 lựa chọn trắc nghiệm (`A`–`D`). */
    fun choose(letter: String) {
        val ui = current() ?: return
        if (ui.revealed || ui.submitting) return
        answer(ui.question, letter)
    }

    /** "Kiểm tra đáp án" (Standard / Practice) hoặc "Lưu câu trả lời" (Exam) cho câu dạng chữ. */
    fun submitText(text: String) {
        val ui = current() ?: return
        if (ui.revealed || ui.submitting) return
        if (text.isBlank()) {
            _events.trySend(QuizPlayEvent.Message("Bạn chưa nhập câu trả lời"))
            return
        }
        answer(ui.question, text)
    }

    /** Exam: lưu câu dạng chữ đang gõ trước khi chuyển câu (nếu khác câu đã lưu). */
    /** Ô nhập đổi chữ (gồm cả lúc đổi câu, ô nhập được nạp lại câu trả lời đã lưu). */
    fun onDraftChanged(text: String) {
        pendingDraft = text
    }

    fun saveDraft(text: String) {
        viewModelScope.launch { saveDraftInternal(text) }
    }

    private suspend fun saveDraftInternal(text: String?) {
        val ui = current() ?: return
        if (ui.submitting || ui.question.questionType == AppConstants.QuestionType.MULTIPLE_CHOICE) return
        val draft = text?.trim().orEmpty()
        if (draft.isEmpty() || draft == ui.currentAnswer?.selectedAnswer) return
        performAnswer(ui.question, draft)
    }

    private suspend fun performAnswer(question: QuestionEntity, value: String) {
        val attemptLocalId = current()?.attemptLocalId ?: return
        val result = answerQuestionUseCase(attemptLocalId, question, value)
        when (result) {
            is AppResult.Success -> update { ui ->
                val old = ui.answers[question.localId]
                val saved = QuizAnswerEntity(
                    attemptLocalId = attemptLocalId, questionLocalId = question.localId,
                    selectedAnswer = value.trim(), isCorrect = result.data.isCorrect,
                    pointsEarned = result.data.pointsEarned, needRemember = old?.needRemember == true
                )
                ui.copy(answers = ui.answers + (question.localId to saved))
            }
            is AppResult.Error -> {
                _events.send(QuizPlayEvent.Message(result.message))
                if (result.message == AnswerQuestionUseCase.MSG_TIME_UP) submit(timeUp = true)
            }
        }
    }

    private fun answer(question: QuestionEntity, value: String) {
        if (savingQuestion == question.localId) return
        savingQuestion = question.localId
        viewModelScope.launch {
            performAnswer(question, value)
            savingQuestion = null
        }
    }

    /** "Đánh dấu cần ghi nhớ" cho câu đang xem (F23). */
    fun toggleRemember() {
        val ui = current() ?: return
        val answer = ui.answers[ui.question.localId] ?: return
        val value = !answer.needRemember
        viewModelScope.launch {
            when (val result = toggleNeedRememberUseCase(ui.attemptLocalId, answer.questionLocalId, value)) {
                is AppResult.Success -> update { it.copy(answers = it.answers + (answer.questionLocalId to answer.copy(needRemember = value))) }
                is AppResult.Error -> _events.send(QuizPlayEvent.Message(result.message))
            }
        }
    }

    // ── Chuyển câu ──

    /** Standard / Practice: "Câu tiếp theo" · câu cuối: "Xem kết quả". */
    fun next() {
        val ui = current() ?: return
        if (ui.isLast) submit() else update { it.copy(index = it.index + 1) }
    }

    fun previous() = update { it.copy(index = (it.index - 1).coerceAtLeast(0)) }

    fun goTo(index: Int) = update { it.copy(index = index.coerceIn(0, it.questions.lastIndex)) }

    /** Exam: cờ "Xem lại" cho câu đang xem. */
    fun toggleFlag() = update { ui ->
        val id = ui.question.localId
        ui.copy(flagged = if (id in ui.flagged) ui.flagged - id else ui.flagged + id)
    }

    // ── Nộp bài ──

    /** Bấm "Nộp bài": lưu draft trước, còn câu bỏ trống ⇒ hỏi lại trước. */
    fun requestSubmit(draftText: String? = null) {
        viewModelScope.launch {
            if (!draftText.isNullOrBlank()) saveDraftInternal(draftText)
            val ui = current() ?: return@launch
            if (submitted || ui.submitting) return@launch
            val unanswered = ui.questions.size - ui.answeredCount
            if (unanswered > 0) _events.send(QuizPlayEvent.ConfirmSubmit(unanswered, ui.remainingSeconds))
            else submit()
        }
    }

    /** Nộp bài thật (đã xác nhận, câu cuối, hoặc hết giờ). */
    fun submit(timeUp: Boolean = false, draftText: String? = null) {
        val ui = current() ?: return
        if (submitted || ui.submitting) return
        update { it.copy(submitting = true) }
        viewModelScope.launch {
            if (!draftText.isNullOrBlank()) saveDraftInternal(draftText)
            val latestUi = current() ?: return@launch
            when (val result = submitQuizUseCase(latestUi.attemptLocalId)) {
                is AppResult.Success -> {
                    submitted = true
                    timerJob?.cancel()
                    if (timeUp) _events.send(QuizPlayEvent.Message(MSG_TIME_UP))
                    _events.send(QuizPlayEvent.ShowResult(result.data.attemptLocalId))
                }
                is AppResult.Error -> {
                    update { it.copy(submitting = false) }
                    _events.send(QuizPlayEvent.Message(result.message))
                }
            }
        }
    }

    /**
     * Đồng hồ Exam tính theo giờ bắt đầu lượt làm ⇒ thoát ra vào lại vẫn đúng thời gian còn lại.
     * Thời gian còn lại chỉ đọc giờ hệ thống 1 lần lúc mở bài; sau đó đếm bằng đồng hồ không chỉnh được
     * (`SystemClock.elapsedRealtime`) ⇒ đổi giờ điện thoại khi đang làm bài không làm thêm / bớt thời gian.
     * `AnswerQuestionUseCase` vẫn kiểm tra lại hạn giờ khi lưu từng câu.
     */
    private fun startTimer(deadline: Long) {
        timerJob?.cancel()
        val remainingMillis = (deadline - System.currentTimeMillis()).coerceIn(0L, MAX_TIMER_MILLIS)
        val endElapsed = SystemClock.elapsedRealtime() + remainingMillis
        timerJob = viewModelScope.launch {
            while (true) {
                val left = ((endElapsed - SystemClock.elapsedRealtime()) / 1000).coerceAtLeast(0)
                update { it.copy(remainingSeconds = left) }
                if (left == 0L) {
                    // Lưu luôn câu đang gõ dở (chưa chuyển câu) rồi mới nộp — vẫn trong EXAM_GRACE_MILLIS
                    submit(timeUp = true, draftText = pendingDraft)
                    break
                }
                delay(1_000)
            }
        }
    }

    private fun current(): QuizPlayUi? = (_uiState.value as? UiState.Success)?.data

    private fun update(change: (QuizPlayUi) -> QuizPlayUi) {
        val ui = current() ?: return
        _uiState.value = UiState.Success(change(ui))
    }

    private companion object {
        const val MSG_RESUMED = "Tiếp tục lượt làm dở"
        const val MSG_TIME_UP = "Hết giờ — bài đã được nộp tự động"
        /** Giờ máy bị lùi về trước lúc bắt đầu ⇒ thời gian còn lại không được vượt giới hạn tối đa của Exam. */
        const val MAX_TIMER_MILLIS = 120 * 60_000L          // = GameRules.EXAM_MAX_MINUTES
    }
}
