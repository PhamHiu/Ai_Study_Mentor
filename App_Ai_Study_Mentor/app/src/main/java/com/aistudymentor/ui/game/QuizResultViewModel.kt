package com.aistudymentor.ui.game

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.repository.AttemptDetail
import com.aistudymentor.usecase.game.GetGameStagesUseCase
import com.aistudymentor.usecase.game.ObserveAttemptUseCase
import com.aistudymentor.usecase.game.SubmitQuizUseCase
import com.aistudymentor.usecase.game.ToggleNeedRememberUseCase
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Dữ liệu màn Kết quả. */
data class QuizResultUi(
    val detail: AttemptDetail,
    /** Thứ tự màn trong game (0 …) — tiêu đề "Kết quả Màn 2". */
    val stageIndex: Int,
    /** Màn kế tiếp của game Standard (`null` nếu là màn cuối / không phải Standard). */
    val nextQuizLocalId: Long?
)

/** [Bước 8 — ViewModel] Kết quả 1 lượt làm (F27, F23, F33; prototype "Kết quả"). Tự cập nhật khi bật "Cần ghi nhớ". */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class QuizResultViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    observeAttemptUseCase: ObserveAttemptUseCase,
    getGameStagesUseCase: GetGameStagesUseCase,
    private val toggleNeedRememberUseCase: ToggleNeedRememberUseCase,
    private val submitQuizUseCase: SubmitQuizUseCase
) : ViewModel() {

    private val attemptLocalId: Long = savedStateHandle[AppConstants.NavArgs.ATTEMPT_LOCAL_ID] ?: 0L

    val uiState: StateFlow<UiState<QuizResultUi>> = observeAttemptUseCase(attemptLocalId)
        .flatMapLatest<AttemptDetail?, UiState<QuizResultUi>> { detail ->
            if (detail == null) {
                flowOf(UiState.Error("Không tìm thấy bài làm"))
            } else {
                getGameStagesUseCase(detail.game.localId).map { game ->
                    val stages = game?.stages.orEmpty()
                    val index = stages.indexOfFirst { it.quizLocalId == detail.quiz.localId }.coerceAtLeast(0)
                    UiState.Success(QuizResultUi(detail, index, stages.getOrNull(index + 1)?.quizLocalId))
                }
            }
        }
        .catch { emit(UiState.Error("Không đọc được kết quả")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    private val _message = MutableSharedFlow<String>()
    val message: SharedFlow<String> = _message.asSharedFlow()

    private val _retryingXp = MutableStateFlow(false)
    val retryingXp = _retryingXp.asStateFlow()

    fun retryXp() {
        if (_retryingXp.value) return
        _retryingXp.value = true
        viewModelScope.launch {
            try {
                when (val result = submitQuizUseCase(attemptLocalId)) {
                    is AppResult.Error -> _message.emit(result.message)
                    is AppResult.Success -> if (result.data.xpPending) {
                        _message.emit("Bài làm đã lưu. Chưa cộng được XP, bạn có thể thử lại.")
                    }
                }
            } finally {
                _retryingXp.value = false
            }
        }
    }

    /** Bật / tắt "Cần ghi nhớ" của 1 câu để ôn tập (F23). Room đổi ⇒ màn tự cập nhật. */
    fun toggleRemember(questionLocalId: Long, value: Boolean) {
        viewModelScope.launch {
            val result = toggleNeedRememberUseCase(attemptLocalId, questionLocalId, value)
            if (result is AppResult.Error) _message.emit(result.message)
        }
    }
}
