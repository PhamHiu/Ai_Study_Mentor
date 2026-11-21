package com.aistudymentor.ui.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.remote.dto.history.HistoryItemDto
import com.aistudymentor.usecase.history.GetBookmarksUseCase
import com.aistudymentor.usecase.history.GetHistoryLibraryUseCase
import com.aistudymentor.usecase.history.HistoryLibrary
import com.aistudymentor.usecase.history.HistorySubject
import com.aistudymentor.usecase.history.ObserveBookmarkReviewStatusUseCase
import com.aistudymentor.usecase.history.SearchHistoryUseCase
import com.aistudymentor.usecase.history.ToggleBookmarkUseCase
import com.aistudymentor.usecase.history.ToggleConversationFavoriteUseCase
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class HistoryTab { ALL, BOOKMARKS, SUBJECTS }

/** Bộ lọc của ô tìm kiếm: tìm theo đoạn chat (mặc định) hoặc theo câu hỏi đã lưu. */
enum class HistorySearchMode { CHATS, QUESTIONS }

data class HistoryScreen(
    val rows: List<HistoryItemDto>,
    val subjects: List<HistorySubject>,
    val visibleSubjects: List<HistorySubject>,
    val totalCount: Int,
    val tab: HistoryTab,
    val selectedSubject: String?
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val searchHistory: SearchHistoryUseCase,
    getLibrary: GetHistoryLibraryUseCase,
    private val getBookmarks: GetBookmarksUseCase,
    private val toggleBookmark: ToggleBookmarkUseCase,
    observeReviewStatus: ObserveBookmarkReviewStatusUseCase,
    private val toggleConversationFavorite: ToggleConversationFavoriteUseCase
) : ViewModel() {
    val query = savedState.getStateFlow("history_query", "")
    val subject = savedState.getStateFlow<String?>("history_subject", null)
    private val savedTab = savedState.getStateFlow("history_tab", HistoryTab.ALL.name)
    private val reload = MutableStateFlow(0)
    val tab = savedTab.map { runCatching { HistoryTab.valueOf(it) }.getOrDefault(HistoryTab.ALL) }

    private val library: StateFlow<UiState<HistoryLibrary>> = reload.flatMapLatest {
        getLibrary().map<HistoryLibrary, UiState<HistoryLibrary>> { UiState.Success(it) }
            .onStart { emit(UiState.Loading) }
            .catch { emit(UiState.Error("Không thể đọc thư viện. Vui lòng thử lại.")) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    private val matches = combine(query, reload) { q, _ -> q }.flatMapLatest { q ->
        searchHistory(q).map<List<HistoryItemDto>, UiState<List<HistoryItemDto>>> { UiState.Success(it) }
            .onStart { emit(UiState.Loading) }
            .catch { emit(UiState.Error("Không thể đọc lịch sử. Vui lòng thử lại.")) }
    }

    val uiState: StateFlow<UiState<HistoryScreen>> =
        combine(library, matches, subject, tab) { overview, result, selected, currentTab ->
            when {
                overview is UiState.Error -> overview
                result is UiState.Error -> result
                overview is UiState.Success && result is UiState.Success -> {
                    val keys = result.data.mapTo(mutableSetOf()) { it.subject.orEmpty().trim() }
                    val rows = result.data.filter {
                        (selected == null || it.subject.orEmpty().trim() == selected) &&
                            (currentTab != HistoryTab.BOOKMARKS || it.isSaved)
                    }
                    UiState.Success(HistoryScreen(rows, overview.data.subjects,
                        overview.data.subjects.filter { it.key in keys },
                        overview.data.items.size, currentTab, selected))
                }
                else -> UiState.Loading
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    fun setQuery(value: String) { if (query.value != value) savedState["history_query"] = value }
    fun setSubject(value: String?) { if (subject.value != value) savedState["history_subject"] = value }
    fun setTab(value: HistoryTab) { if (savedTab.value != value.name) savedState["history_tab"] = value.name }
    fun openSubject(value: String) {
        setSubject(value)
        setTab(HistoryTab.ALL)
    }
    fun retry() { reload.value++ }

    // ── Bộ lọc "Câu hỏi": câu trả lời đã lưu (cùng nguồn với màn Câu trả lời đã lưu) ──

    private val savedMode = savedState.getStateFlow("history_mode", HistorySearchMode.CHATS.name)
    val mode: StateFlow<HistorySearchMode> =
        savedMode.map { runCatching { HistorySearchMode.valueOf(it) }.getOrDefault(HistorySearchMode.CHATS) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, HistorySearchMode.CHATS)

    private val events = Channel<String>(Channel.BUFFERED)
    val message = events.receiveAsFlow()
    private val _pending = MutableStateFlow<Set<String>>(emptySet())
    val pending = _pending.asStateFlow()

    val reviewStatus = reload.flatMapLatest { observeReviewStatus().catch { emit(emptyMap()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())
    /** Toàn bộ hội thoại (không lọc) ⇒ thẻ câu hỏi hiện đúng tên hội thoại chứa nó. */
    val conversations = reload.flatMapLatest { searchHistory().catch { emit(emptyList()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savedAnswers: StateFlow<UiState<List<MessageEntity>>> = combine(query, reload) { q, _ -> q }.flatMapLatest { q ->
        getBookmarks(q).map<List<MessageEntity>, UiState<List<MessageEntity>>> {
            if (it.isEmpty()) UiState.Empty else UiState.Success(it)
        }.onStart { emit(UiState.Loading) }
            .catch { emit(UiState.Error("Không thể đọc các câu trả lời đã lưu.")) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    fun setMode(value: HistorySearchMode) { if (savedMode.value != value.name) savedState["history_mode"] = value.name }

    /** Bookmark ở từng dòng hội thoại: lưu / bỏ lưu cả hội thoại (đồng bộ với nút Lưu ở màn Chat). */
    fun toggleConversationSaved(conversationLocalId: Long) {
        val key = "conversation:$conversationLocalId"
        if (key in _pending.value) return
        _pending.value += key
        viewModelScope.launch {
            try {
                when (val result = toggleConversationFavorite(conversationLocalId)) {
                    is AppResult.Error -> events.send(result.message)
                    // Danh sách Room tự cập nhật; báo thêm vì hội thoại có câu trả lời đã lưu vẫn hiện bookmark tô kín
                    is AppResult.Success -> events.send(if (result.data) "Đã lưu hội thoại" else "Đã bỏ lưu hội thoại")
                }
            } finally { _pending.value -= key }
        }
    }

    fun toggleSaved(uid: String) {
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
}
