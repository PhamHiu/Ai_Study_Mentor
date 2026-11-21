package com.aistudymentor.ui.game

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.remote.dto.game.CreateGameRequestDto
import com.aistudymentor.usecase.game.CreateGameUseCase
import com.aistudymentor.usecase.game.DeleteGameUseCase
import com.aistudymentor.usecase.game.GameCard
import com.aistudymentor.usecase.game.GameSettings
import com.aistudymentor.usecase.game.GetGameLibraryUseCase
import com.aistudymentor.usecase.game.GetGameSettingsUseCase
import com.aistudymentor.usecase.game.ObserveOnlineUseCase
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppConstants.GameMode
import com.aistudymentor.utils.AppConstants.QuestionType
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Mở màn tiếp theo sau khi bấm thẻ game / tạo game xong. */
sealed interface GameNav {
    data class Stages(val gameLocalId: Long) : GameNav
    data class Quiz(val quizLocalId: Long) : GameNav
}

/** Dữ liệu form của popup tạo game (giữ trong ViewModel để xoay màn hình không mất). */
data class CreateGameForm(
    val mode: String = GameMode.STANDARD,
    val questionType: String = QuestionType.MULTIPLE_CHOICE,
    val questionCount: Int = 15,
    val minutes: Int = 15,
    /** Người dùng đã tự chỉnh thời gian ⇒ đổi số câu không tự tính lại thời gian. */
    val minutesTouched: Boolean = false
)

/**
 * [Bước 8 — ViewModel] Danh sách game + popup tạo game (F21, F22). Popup dùng chung ViewModel này
 * (`by viewModels({ requireParentFragment() })` — 06, Mục 7.1).
 */
@HiltViewModel
class GameListViewModel @Inject constructor(
    getGameLibraryUseCase: GetGameLibraryUseCase,
    private val createGameUseCase: CreateGameUseCase,
    private val getGameSettingsUseCase: GetGameSettingsUseCase,
    private val deleteGameUseCase: DeleteGameUseCase,
    observeOnlineUseCase: ObserveOnlineUseCase
) : ViewModel() {

    /** Bộ lọc: `null` = Tất cả, còn lại = `AppConstants.GameMode.*`. */
    private val filter = MutableStateFlow<String?>(null)

    val uiState: StateFlow<UiState<List<GameCard>>> =
        combine<List<GameCard>, String?, UiState<List<GameCard>>>(getGameLibraryUseCase(), filter) { games, mode ->
            val shown = if (mode == null) games else games.filter { it.gameMode == mode }
            if (shown.isEmpty()) UiState.Empty else UiState.Success(shown)
        }
            .catch { emit(UiState.Error("Không đọc được danh sách game")) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    val isFiltered: Boolean get() = filter.value != null

    private val _settings = MutableStateFlow<GameSettings?>(null)
    val settings: StateFlow<GameSettings?> = _settings.asStateFlow()

    private val _form = MutableStateFlow(CreateGameForm())
    val form: StateFlow<CreateGameForm> = _form.asStateFlow()

    private val _createState = MutableStateFlow<UiState<Unit>>(UiState.Idle)
    val createState: StateFlow<UiState<Unit>> = _createState.asStateFlow()

    /** Có mạng hay không — mất mạng thì popup khóa nút tạo game (tạo game phải gọi AI). */
    val isOnline: StateFlow<Boolean> = observeOnlineUseCase()
        .catch { emit(true) }                                  // không đọc được trạng thái mạng ⇒ không chặn người dùng
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    private val _navigation = Channel<GameNav>(Channel.BUFFERED)
    val navigation: Flow<GameNav> = _navigation.receiveAsFlow()

    /** Thông báo ngắn (Toast): đã xóa game / lỗi khi xóa. */
    private val _message = Channel<String>(Channel.BUFFERED)
    val message: Flow<String> = _message.receiveAsFlow()

    init {
        viewModelScope.launch {
            val loaded = getGameSettingsUseCase()
            _settings.value = loaded
            _form.update { clamp(it, loaded) }
        }
    }

    fun setFilter(mode: String?) { filter.value = mode }

    /** Bấm 1 thẻ game: Standard ⇒ bản đồ 3 màn; Exam / Luyện tập ⇒ vào làm bài luôn. */
    fun open(game: GameCard) {
        val nav = if (game.gameMode == GameMode.STANDARD) {
            GameNav.Stages(game.gameLocalId)
        } else {
            GameNav.Quiz(game.stages.firstOrNull()?.quizLocalId ?: return)
        }
        _navigation.trySend(nav)
    }

    /** Xóa 1 game sau khi người dùng đã xác nhận. Room đổi ⇒ danh sách tự cập nhật. */
    fun delete(game: GameCard) {
        viewModelScope.launch {
            _message.trySend(
                when (val result = deleteGameUseCase(game.gameLocalId)) {
                    is AppResult.Success -> "Đã xóa trò chơi"
                    is AppResult.Error -> result.message
                }
            )
        }
    }

    // ── Popup tạo game ──

    /** Mở popup: xóa lỗi / trạng thái cũ. */
    fun startCreate() { _createState.value = UiState.Idle }

    /** Người dùng sửa chủ đề ⇒ ẩn lỗi cũ ("Vui lòng nhập chủ đề", AI không tạo được câu…). Đang tạo thì giữ nguyên. */
    fun clearCreateError() {
        if (_createState.value is UiState.Error) _createState.value = UiState.Idle
    }

    fun setMode(mode: String) = _form.update { form ->
        // Standard không có loại "Trộn"
        val type = if (mode == GameMode.STANDARD && form.questionType == CreateGameRequestDto.TYPE_MIXED) {
            QuestionType.MULTIPLE_CHOICE
        } else form.questionType
        form.copy(mode = mode, questionType = type)
    }

    fun setQuestionType(type: String) = _form.update { it.copy(questionType = type) }

    fun changeCount(delta: Int) = _form.update { form ->
        clamp(form.copy(questionCount = form.questionCount + delta), _settings.value)
    }

    fun setCount(count: Int) = _form.update { form ->
        clamp(form.copy(questionCount = count), _settings.value)
    }

    fun changeMinutes(delta: Int) = _form.update { form ->
        clamp(form.copy(minutes = form.minutes + delta, minutesTouched = true), _settings.value)
    }

    fun setMinutes(minutes: Int) = _form.update { form ->
        clamp(form.copy(minutes = minutes, minutesTouched = true), _settings.value)
    }

    fun create(topic: String) {
        if (_createState.value is UiState.Loading) return     // chặn bấm 2 lần
        if (!isOnline.value) {
            _createState.value = UiState.Error(OFFLINE_MESSAGE)
            return
        }
        if (topic.isBlank()) {
            _createState.value = UiState.Error("Vui lòng nhập chủ đề")
            return
        }
        val form = _form.value
        val request = CreateGameRequestDto(
            gameMode = form.mode,
            topic = topic,
            questionType = form.questionType,
            questionCount = form.questionCount.takeIf { form.mode == GameMode.EXAM },
            timeLimitMinutes = form.minutes.takeIf { form.mode == GameMode.EXAM }
        )
        viewModelScope.launch {
            _createState.value = UiState.Loading
            when (val result = createGameUseCase(request)) {
                is AppResult.Success -> {
                    _createState.value = UiState.Success(Unit)
                    val saved = result.data
                    _navigation.trySend(
                        if (form.mode == GameMode.STANDARD) GameNav.Stages(saved.gameLocalId)
                        else GameNav.Quiz(saved.quizLocalIds.first())
                    )
                }
                is AppResult.Error -> _createState.value = UiState.Error(result.message)
            }
        }
    }

    private fun minutesPerQuestion(): Int =
        _settings.value?.examMinutesPerQuestion ?: AppConstants.Defaults.EXAM_MINUTES_PER_QUESTION

    /**
     * Giữ số câu trong 1 – tối đa, thời gian trong 1 – 120 phút.
     * Chưa tự chỉnh thời gian ⇒ thời gian = số câu × phút / câu (mặc định 1 phút / câu).
     */
    private fun clamp(form: CreateGameForm, settings: GameSettings?): CreateGameForm {
        val max = settings?.maxQuestions ?: AppConstants.Defaults.MAX_QUESTIONS
        val count = form.questionCount.coerceIn(1, max)
        val minutes = if (form.minutesTouched) form.minutes else count * minutesPerQuestion()
        return form.copy(questionCount = count, minutes = minutes.coerceIn(1, MAX_MINUTES))
    }

    private companion object {
        const val MAX_MINUTES = 120
        const val OFFLINE_MESSAGE = "Cần kết nối mạng để tạo game"
    }
}
