package com.aistudymentor.ui.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.local.entity.QuizAnswerEntity
import com.aistudymentor.data.local.entity.QuizAttemptEntity
import com.aistudymentor.usecase.chat.ObserveMessagesUseCase
import com.aistudymentor.usecase.game.*
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*

/** Dữ liệu đã lưu trên máy; Fragment chỉ dựng lại giao diện từ trạng thái này. */
data class PracticeSession(
    val content: QuizContent,
    val attempt: QuizAttemptEntity,
    val answers: Map<Long, QuizAnswerEntity>,
    val index: Int,
    val busy: Boolean = false
) {
    val done: Boolean get() = attempt.status == AppConstants.AttemptStatus.DONE
    val xpPending: Boolean get() = done && attempt.xpEarned == null
    val score: Double get() = attempt.score ?: answers.values.sumOf { it.pointsEarned }
}

/** Giữ UI của B, dùng luồng làm bài/XP thật của C/D. Không gọi DAO/Repository trực tiếp. */
@HiltViewModel
class PracticePlayViewModel @Inject constructor(
    private val saved: SavedStateHandle,
    private val getQuiz: GetQuizUseCase,
    private val startQuiz: StartQuizUseCase,
    private val answerQuestion: AnswerQuestionUseCase,
    private val submitQuiz: SubmitQuizUseCase,
    private val observeAttempt: ObserveAttemptUseCase,
    private val rememberQuestion: ToggleNeedRememberUseCase,
    private val chatActions: ObserveMessagesUseCase
) : ViewModel() {
    private val quizId: Long = saved["quizLocalId"] ?: -1L
    private val _uiState = MutableStateFlow<UiState<PracticeSession>>(UiState.Loading)
    val uiState = _uiState.asStateFlow()
    private val events = Channel<String>(Channel.BUFFERED)
    val message = events.receiveAsFlow()
    private var observer: Job? = null
    private var operationRunning = false

    init { load() }

    fun load(forceNew: Boolean = false) {
        if (operationRunning) return
        operationRunning = true
        _uiState.value = UiState.Loading
        viewModelScope.launch {
            try {
                observer?.cancelAndJoin()
                val content = when (val r = getQuiz(quizId)) {
                    is AppResult.Success -> r.data
                    is AppResult.Error -> { _uiState.value = UiState.Error(r.message); return@launch }
                }
                if (content.game.gameMode != AppConstants.GameMode.PRACTICE) {
                    _uiState.value = UiState.Error("Đây không phải bộ luyện tập từ hội thoại.")
                    return@launch
                }
                val storedId = if (forceNew) 0L else saved.get<Long>("practice_attempt_id") ?: 0L
                val detail = if (storedId > 0) observeAttempt(storedId).first() else null
                val started = if (detail != null && detail.quiz.localId == quizId) {
                    StartedQuiz(detail.attempt, detail.answers, resumed = true)
                } else when (val r = startQuiz(quizId)) {
                    is AppResult.Success -> r.data
                    is AppResult.Error -> { _uiState.value = UiState.Error(r.message); return@launch }
                }
                val answers = started.answers.associateBy { it.questionLocalId }
                val firstOpen = content.questions.indexOfFirst { answers[it.localId]?.selectedAnswer == null }
                    .takeIf { it >= 0 } ?: content.questions.lastIndex
                val index = if (forceNew) 0 else saved.get<Int>("practice_index") ?: firstOpen
                saved["practice_attempt_id"] = started.attempt.localId
                saved["practice_index"] = index.coerceIn(content.questions.indices)
                operationRunning = false
                _uiState.value = UiState.Success(PracticeSession(content, started.attempt, answers,
                    index.coerceIn(content.questions.indices)))
                observer = viewModelScope.launch {
                    observeAttempt(started.attempt.localId).collect { row ->
                        if (row == null) _uiState.value = UiState.Empty
                        else current()?.takeIf { it.attempt.localId == row.attempt.localId }?.let {
                            _uiState.value = UiState.Success(it.copy(attempt = row.attempt,
                                answers = row.answers.associateBy { a -> a.questionLocalId }, busy = operationRunning))
                        }
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _uiState.value = UiState.Error("Không thể mở bài luyện tập. Vui lòng thử lại.") }
            finally { setBusy(false) }
        }
    }

    fun answer(value: String) {
        val session = current() ?: return
        if (session.done || operationRunning) return
        val question = session.content.questions[session.index]
        if (!session.answers[question.localId]?.selectedAnswer.isNullOrBlank()) return
        mutate { ui ->
            when (val r = answerQuestion(ui.attempt.localId, question, value)) {
                is AppResult.Error -> events.send(r.message)
                is AppResult.Success -> refresh(ui)
            }
        }
    }

    fun next() {
        val ui = current() ?: return
        if (operationRunning || ui.done) return
        if (ui.index == ui.content.questions.lastIndex) submit() else moveTo(ui.index + 1)
    }

    fun previous() { current()?.let { moveTo((it.index - 1).coerceAtLeast(0)) } }

    private fun moveTo(index: Int) {
        val ui = current() ?: return
        if (operationRunning || ui.done) return
        saved["practice_index"] = index
        _uiState.value = UiState.Success(ui.copy(index = index))
    }

    fun submit() {
        val ui = current() ?: return
        if (ui.done) return
        settle()
    }

    fun retryXp() {
        if (current()?.xpPending == true) settle()
    }

    private fun settle() = mutate { ui ->
        when (val r = submitQuiz(ui.attempt.localId)) {
            is AppResult.Error -> events.send(r.message)
            is AppResult.Success -> refresh(ui)
        }
    }

    fun restart() {
        val ui = current() ?: return
        if (ui.done && !operationRunning) load(forceNew = true)
    }

    private fun mutate(action: suspend (PracticeSession) -> Unit) {
        val ui = current() ?: return
        if (operationRunning) return
        setBusy(true)
        viewModelScope.launch {
            try { action(ui) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { events.send("Chưa lưu được bài làm. Vui lòng thử lại.") }
            finally { setBusy(false) }
        }
    }

    private suspend fun refresh(ui: PracticeSession) {
        val row = observeAttempt(ui.attempt.localId).first() ?: return
        val latest = current() ?: ui
        _uiState.value = UiState.Success(latest.copy(attempt = row.attempt,
            answers = row.answers.associateBy { it.questionLocalId }, busy = operationRunning))
    }

    private fun setBusy(value: Boolean) {
        operationRunning = value
        current()?.let { _uiState.value = UiState.Success(it.copy(busy = value)) }
    }

    private fun current(): PracticeSession? = (_uiState.value as? UiState.Success)?.data

    suspend fun loadStudentDisplayName(): String = chatActions.getStudentDisplayName()

    suspend fun saveDifficultQuestionToBookmark(
        questionLocalId: Long, questionText: String, correctAnswer: String, explanation: String
    ): AppResult<Long> {
        val ui = current() ?: return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Chưa mở bài luyện tập.")
        val result = chatActions.saveDifficultQuestionToBookmark(ui.content.game.conversationLocalId,
            questionText, correctAnswer, explanation)
        if (result is AppResult.Success) {
            when (val remembered = rememberQuestion(ui.attempt.localId, questionLocalId, true)) {
                is AppResult.Error -> events.send(remembered.message)
                is AppResult.Success -> Unit
            }
        }
        return result
    }

    suspend fun explainPracticeQuestionWithAi(
        questionText: String,
        correctAnswer: String,
        userAnswer: String,
        topic: String? = null,
        pregenExplanation: String? = null
    ) = chatActions.explainPracticeQuestionWithAi(questionText, correctAnswer, userAnswer, topic, pregenExplanation)
}
