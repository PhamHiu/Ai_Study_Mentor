package com.aistudymentor.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.usecase.history.GetBookmarksUseCase
import com.aistudymentor.usecase.history.SearchHistoryUseCase
import com.aistudymentor.usecase.history.ObserveBookmarkReviewStatusUseCase
import com.aistudymentor.usecase.history.ToggleBookmarkUseCase
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BookmarkViewModel @Inject constructor(
    private val getBookmarks: GetBookmarksUseCase,
    private val toggleBookmark: ToggleBookmarkUseCase,
    searchHistory: SearchHistoryUseCase,
    observeReviewStatus: ObserveBookmarkReviewStatusUseCase
) : ViewModel() {
    private val reload = MutableStateFlow(0)
    private val events = Channel<String>(Channel.BUFFERED)
    val message = events.receiveAsFlow()
    private val _pending = MutableStateFlow<Set<String>>(emptySet())
    val pending = _pending.asStateFlow()
    val reviewStatus = reload.flatMapLatest { observeReviewStatus().catch { emit(emptyMap()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())
    val conversations = reload.flatMapLatest { searchHistory().catch { emit(emptyList()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val uiState: StateFlow<UiState<List<MessageEntity>>> = reload.flatMapLatest {
        getBookmarks().map<List<MessageEntity>, UiState<List<MessageEntity>>> {
            if (it.isEmpty()) UiState.Empty else UiState.Success(it)
        }.onStart { emit(UiState.Loading) }
            .catch { emit(UiState.Error("Không thể đọc các câu trả lời đã lưu.")) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    fun toggle(uid: String) {
        if (uid in _pending.value) return
        _pending.value += uid
        viewModelScope.launch {
            try {
                when (val result = toggleBookmark(uid)) {
                    is AppResult.Error -> events.send(result.message)
                    is AppResult.Success -> Unit // danh sách Room tự cập nhật
                }
            } finally { _pending.value -= uid }
        }
    }
    fun retry() { reload.value++ }
}
