package com.aistudymentor.ui.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.remote.dto.history.HistoryItemDto
import com.aistudymentor.usecase.history.ObserveConversationReviewStatusUseCase
import com.aistudymentor.usecase.history.ObserveHistoryConversationUseCase
import com.aistudymentor.usecase.history.ObserveHistoryMessagesUseCase
import com.aistudymentor.usecase.history.ReviewConversationUseCase
import com.aistudymentor.usecase.history.ToggleBookmarkUseCase
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ConversationReviewContent(val conversation: HistoryItemDto, val messages: List<MessageEntity>)

data class ConversationReviewAction(
    val busy: Boolean = false,
    val awardedToday: Boolean? = null,
    val earnedXp: Int? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ConversationReviewViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val observeConversation: ObserveHistoryConversationUseCase,
    private val observeMessages: ObserveHistoryMessagesUseCase,
    private val toggleBookmark: ToggleBookmarkUseCase,
    private val reviewConversation: ReviewConversationUseCase,
    private val observeReviewStatus: ObserveConversationReviewStatusUseCase,
    private val readHistoryAttachment: com.aistudymentor.usecase.history.ReadHistoryAttachmentUseCase
) : ViewModel() {
    private val localId = savedState.get<Long>(AppConstants.NavArgs.CONVERSATION_LOCAL_ID) ?: 0L
    private val reload = MutableStateFlow(0)
    private val events = Channel<String>(Channel.BUFFERED)
    val message = events.receiveAsFlow()
    private val _pending = MutableStateFlow<Set<String>>(emptySet())
    val pending = _pending.asStateFlow()
    private val _reviewing = MutableStateFlow(false)
    private val _earnedXp = MutableStateFlow<Int?>(null)
    private val statusRefresh = MutableStateFlow(0)
    private val awardedToday = statusRefresh.flatMapLatest {
        observeReviewStatus(localId).onStart { emit(null) }.catch { emit(null) }
    }
    val reviewAction: StateFlow<ConversationReviewAction> = combine(
        _reviewing, awardedToday, _earnedXp
    ) { busy, awarded, earned -> ConversationReviewAction(busy, awarded, earned) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ConversationReviewAction())

    val uiState: StateFlow<UiState<ConversationReviewContent>> = reload.flatMapLatest {
        combine(observeConversation(localId), observeMessages(localId)) { conversation, messages ->
            if (conversation == null || messages.isEmpty()) UiState.Empty
            else UiState.Success(ConversationReviewContent(conversation, messages))
        }.onStart { emit(UiState.Loading) }
            .catch { emit(UiState.Error("Không thể mở hội thoại. Vui lòng thử lại.")) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)

    fun toggle(uid: String) {
        if (uid in _pending.value) return
        _pending.value += uid
        viewModelScope.launch {
            try {
                when (val result = toggleBookmark(uid)) {
                    is AppResult.Error -> events.send(result.message)
                    is AppResult.Success -> Unit
                }
            } finally { _pending.value -= uid }
        }
    }

    fun review() {
        if (_reviewing.value) return
        _reviewing.value = true
        viewModelScope.launch {
            try {
                when (val result = reviewConversation(localId)) {
                    is AppResult.Success -> {
                        _earnedXp.value = result.data
                        statusRefresh.value++
                    }
                    is AppResult.Error -> events.send(result.message)
                }
            } finally { _reviewing.value = false }
        }
    }
    suspend fun readAttachment(uid: String) = readHistoryAttachment(uid, thumbnail = true)
    fun retry() { reload.value++; statusRefresh.value++ }

    fun consumeFocusMessage(): String? {
        if (savedState.get<Boolean>("review_focus_consumed") == true) return null
        savedState["review_focus_consumed"] = true
        return savedState.get<String>("messageUid")?.takeIf { it.isNotBlank() }
    }
}
