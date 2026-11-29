package com.aistudymentor.ui.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.repository.AttachedFileInfo
import com.aistudymentor.usecase.chat.AskQuestionUseCase
import com.aistudymentor.usecase.chat.AttachFileUseCase
import com.aistudymentor.usecase.chat.CheckDuplicateQuestionUseCase
import com.aistudymentor.usecase.chat.GetAiAnswerUseCase
import com.aistudymentor.usecase.chat.ImproveAnswerUseCase
import com.aistudymentor.usecase.chat.ObserveMessagesUseCase
import com.aistudymentor.usecase.chat.RenameConversationUseCase
import com.aistudymentor.usecase.chat.SuggestConversationTitleUseCase
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class GuardAlertType {
    BLOCKED_CONTENT,
    RATE_LIMIT,
    QUOTA_EXCEEDED,
    INVALID_FILE
}

/** Số hội thoại đã lưu hiện ở bảng lịch sử nhanh của màn Chat. */
internal const val PANEL_SAVED_LIMIT = 5

/** Cảnh báo chặn từ khóa xấu, gửi quá nhanh hoặc hết lượt hỏi AI trong ngày (`#m-guard` — F44, F45). */
data class GuardAlertState(
    val type: GuardAlertType,
    val title: String,
    val message: String
)

/** Dữ liệu hiển thị hộp thoại phát hiện câu hỏi trùng lặp (`#m-dup` — 06, Mục 9.2). */
data class DuplicatePromptState(
    val matchedConversationLocalId: Long,
    val matchedTitle: String,
    val matchedSubject: String?,
    val matchedMessageCount: Int,
    val matchedHasBookmark: Boolean,
    val matchedUpdatedAt: Long,
    val pendingQuestionText: String,
    val pendingAttachmentPath: String?
)

/**
 * [Bước 8 — ViewModel] Điều phối toàn bộ màn Hỏi AI & Hội thoại (06, Mục 3, 5.2, 9.2; Chủ: B).
 *
 * Tuân thủ nghiêm ngặt luật A2 & A4:
 * - Chỉ gọi 6 UseCase trong `usecase/chat/`, không gọi trực tiếp Repository hay giữ `Context`.
 * - Danh sách tin nhắn và thông tin hội thoại được đọc qua `Flow` từ Room.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val attachFileUseCase: AttachFileUseCase,
    private val checkDuplicateQuestionUseCase: CheckDuplicateQuestionUseCase,
    private val askQuestionUseCase: AskQuestionUseCase,
    private val getAiAnswerUseCase: GetAiAnswerUseCase,
    private val improveAnswerUseCase: ImproveAnswerUseCase,
    private val observeMessagesUseCase: ObserveMessagesUseCase,
    private val renameConversationUseCase: RenameConversationUseCase,
    private val suggestConversationTitleUseCase: SuggestConversationTitleUseCase,
    private val accountRepository: com.aistudymentor.data.repository.IAccountRepository,
    private val streamBus: com.aistudymentor.usecase.chat.AiStreamBus,
    private val observeChatXpUseCase: com.aistudymentor.usecase.gamification.ObserveChatXpUseCase,
    searchHistoryUseCase: com.aistudymentor.usecase.history.SearchHistoryUseCase,
    private val getProfileUseCase: com.aistudymentor.usecase.profile.GetProfileUseCase
) : ViewModel() {

    // ── Bảng lịch sử nhanh (☰ trên thanh tiêu đề) ──
    /** Từ khóa ô tìm hội thoại trong bảng (rỗng ⇒ hiện tất cả). Tìm theo tên + nội dung tin nhắn như trang Lịch sử. */
    private val panelQuery = MutableStateFlow("")
    private val panelConversations = panelQuery
        .flatMapLatest { q -> searchHistoryUseCase(q).catch { emit(emptyList()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setPanelQuery(value: String) { panelQuery.value = value }
    fun isPanelSearching(): Boolean = panelQuery.value.isNotBlank()
    /**
     * Danh mục "Đã lưu": mọi hội thoại đã lưu (lưu cả hội thoại hoặc có câu trả lời đã lưu), mới nhất trước.
     * Màn hình hiện [PANEL_SAVED_LIMIT] thẻ đầu, quá thì có "Xem thêm".
     */
    val panelSaved: StateFlow<List<com.aistudymentor.data.remote.dto.history.HistoryItemDto>> = panelConversations
        .map { list -> list.filter { it.isSaved } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    /** Danh mục "Lịch sử": mọi hội thoại, mới nhất trước (Repository đã sắp theo thời gian cập nhật). */
    val panelHistory: StateFlow<List<com.aistudymentor.data.remote.dto.history.HistoryItemDto>> = panelConversations

    /** Gợi ý câu hỏi ở màn bắt đầu: theo môn quan tâm trong hồ sơ + chủ đề gần đây (không còn 2 câu mẫu cố định). */
    private val _starterSuggestions = MutableStateFlow<List<String>>(emptyList())
    val starterSuggestions: StateFlow<List<String>> = _starterSuggestions.asStateFlow()

    private val _conversationLocalId = MutableStateFlow(
        savedStateHandle.get<Long>(AppConstants.NavArgs.CONVERSATION_LOCAL_ID) ?: -1L
    )
    val conversationLocalId: StateFlow<Long> = _conversationLocalId.asStateFlow()

    /** Chữ AI đang chảy về của hội thoại hiện tại (null/rỗng khi không có) — ChatFragment hiện thẻ trả lời tạm. */
    val streamingAnswer: StateFlow<com.aistudymentor.usecase.chat.StreamingAnswer?> = kotlinx.coroutines.flow.combine(streamBus.streams, _conversationLocalId) { all, id ->
        streamBus.latestFor(all, id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun wasAnswerStreamed(conversationLocalId: Long, createdAt: Long): Boolean =
        streamBus.wasStreamed(conversationLocalId, createdAt)

    /**
     * Xóa thẻ streaming tạm ngay tại thời điểm RecyclerView đã render xong tin nhắn chính thức (tránh nháy ẩn/hiện).
     * Chỉ bỏ luồng của các câu hỏi [answeredUserMessageIds] đã có câu trả lời, luồng của câu khác vẫn chạy tiếp.
     */
    fun clearStreamingAnswer(answeredUserMessageIds: Collection<Long>) {
        streamBus.endAll(answeredUserMessageIds)
    }

    val conversation: StateFlow<ConversationEntity?> = _conversationLocalId
        .flatMapLatest { id ->
            if (id > 0L) observeMessagesUseCase.observeConversation(id) else flowOf(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val messages: StateFlow<List<MessageEntity>> = _conversationLocalId
        .flatMapLatest { id ->
            if (id > 0L) observeMessagesUseCase(id) else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // D/F33: chỉ hiển thị XP đã commit; đổi hội thoại hủy subscription cũ.
    val messageXp: StateFlow<Map<String, Long>> = _conversationLocalId
        .flatMapLatest { observeChatXpUseCase(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _attachedFile = MutableStateFlow<AttachedFileInfo?>(null)
    val attachedFile: StateFlow<AttachedFileInfo?> = _attachedFile.asStateFlow()

    /** Mặc định = phong cách giải thích người dùng chọn trong hồ sơ (CONCISE khi hồ sơ chưa chọn); đổi ở chat thì giữ lựa chọn đó. */
    private val _selectedStyle = MutableStateFlow(AppConstants.ExplanationStyle.CONCISE)
    val selectedStyle: StateFlow<String> = _selectedStyle.asStateFlow()
    private var styleChosenInChat = false

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _busyMessage = MutableStateFlow("Đang phân tích câu hỏi…")
    val busyMessage: StateFlow<String> = _busyMessage.asStateFlow()

    val isOffline: StateFlow<Boolean> = observeMessagesUseCase.observeOnlineState()
        .map { !it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), !observeMessagesUseCase.isOnlineNow())

    private val _quotaState = MutableStateFlow(
        AppConstants.Defaults.CHAT_PER_DAY to AppConstants.Defaults.CHAT_PER_DAY
    )
    val quotaState: StateFlow<Pair<Int, Int>> = _quotaState.asStateFlow()

    private val _guardAlert = MutableStateFlow<GuardAlertState?>(null)
    val guardAlert: StateFlow<GuardAlertState?> = _guardAlert.asStateFlow()

    private val _duplicatePrompt = MutableStateFlow<DuplicatePromptState?>(null)
    val duplicatePrompt: StateFlow<DuplicatePromptState?> = _duplicatePrompt.asStateFlow()

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    private val _conversationQuotaExhausted = MutableStateFlow(false)
    val conversationQuotaExhausted: StateFlow<Boolean> = _conversationQuotaExhausted.asStateFlow()

    private val recentSubmitTimestamps = ArrayDeque<Long>()
    private var rateLimitUntilMillis: Long = 0L

    init {
        applyProfileStyle()
        refreshQuota()
        observeConversationDuplicateFlag()
        observeNetworkReconnection()
    }

    /** Tự động gửi các câu hỏi `RECEIVED` đang chờ khi người dùng bật mạng trở lại. */
    private fun observeNetworkReconnection() {
        viewModelScope.launch {
            var wasOffline = isOffline.value
            isOffline.collect { offline ->
                if (wasOffline && !offline) {
                    syncPendingMessagesInCurrentConversation()
                }
                wasOffline = offline
            }
        }
    }

    /** Khi mở 1 hội thoại cũ có gắn cờ `duplicate_of_local_id` (do SyncWorker phát hiện lúc có mạng). */
    private fun observeConversationDuplicateFlag() {
        viewModelScope.launch {
            conversation.collect { conv ->
                val dupId = conv?.duplicateOfLocalId
                if (conv != null && dupId != null && dupId > 0L && _duplicatePrompt.value == null) {
                    val matched = observeMessagesUseCase.getConversation(dupId)
                    if (matched != null) {
                        _duplicatePrompt.value = DuplicatePromptState(
                            matchedConversationLocalId = matched.localId,
                            matchedTitle = matched.title ?: "Hội thoại trước đây",
                            matchedSubject = matched.subject,
                            matchedMessageCount = observeMessagesUseCase.countMessages(matched.localId),
                            matchedHasBookmark = matched.isFavorite,
                            matchedUpdatedAt = matched.updatedAt,
                            pendingQuestionText = "",
                            pendingAttachmentPath = null
                        )
                    }
                }
            }
        }
    }

    fun refreshQuota() {
        viewModelScope.launch {
            val (remaining, max) = observeMessagesUseCase.getRemainingChatQuota()
            val finalRemaining = if (_conversationQuotaExhausted.value) 0 else remaining
            _quotaState.value = finalRemaining to max
            if (finalRemaining <= 0) {
                val activeConvId = _conversationLocalId.value.takeIf { it > 0L }
                if (activeConvId != null) {
                    val alreadyHasQuotaCard = messages.value.any {
                        it.content.startsWith(com.aistudymentor.data.repository.ChatRepositoryImpl.QUOTA_MESSAGE_PREFIX)
                    }
                    if (!alreadyHasQuotaCard) {
                        askQuestionUseCase.recordQuotaExceeded(activeConvId, max)
                    }
                }
            }
        }
    }

    fun setExplanationStyle(style: String) {
        if (style in AppConstants.ExplanationStyle.ALL) {
            styleChosenInChat = true
            _selectedStyle.value = style
        }
    }

    /** Theo dõi hồ sơ: sửa phong cách ở Hồ sơ ⇒ chat đổi theo, trừ khi người dùng đã tự chọn trong màn chat này. */
    private fun applyProfileStyle() {
        viewModelScope.launch {
            getProfileUseCase()
                .map { it?.explanationStyle?.takeIf { s -> s in AppConstants.ExplanationStyle.ALL } }
                .catch { emit(null) }
                .collect { style -> if (style != null && !styleChosenInChat) _selectedStyle.value = style }
        }
    }

    fun dismissGuardAlert() {
        _guardAlert.value = null
    }

    fun attachFile(uriString: String) {
        viewModelScope.launch {
            when (val result = attachFileUseCase(uriString)) {
                is AppResult.Success -> {
                    _attachedFile.value = result.data
                    _guardAlert.value = null
                }
                is AppResult.Error -> {
                    _guardAlert.value = GuardAlertState(
                        type = GuardAlertType.INVALID_FILE,
                        title = if (result.code == com.aistudymentor.data.repository.ChatRepositoryImpl.ERROR_FILE_TOO_LARGE) "Tệp quá lớn" else "Tệp đính kèm không được hỗ trợ",
                        message = result.message
                    )
                }
            }
        }
    }

    fun clearAttachment() {
        _attachedFile.value = null
    }

    /**
     * Người dùng bấm "Bắt đầu hội thoại" (từ màn khởi đầu `#m-ask`) hoặc nút Gửi (thanh chat `#m-chat`).
     *
     * Xử lý đầy đủ 3 trạng thái bảo vệ trong `#m-guard` (F44, F45):
     * 1. Chửi bậy / từ ngữ tục tĩu (Tiếng Việt, Tiếng Anh, viết tắt) ⇒ che mờ tin nhắn `••••• •••• ••••••• •••` + thẻ đỏ "Câu hỏi chưa được gửi".
     * 2. Nhắn quá nhanh / gửi liên tục (spam) ⇒ gửi thẻ xanh "Bạn đang gửi quá nhanh (Chờ 20 giây...)".
     * 3. Hết lượt hỏi trong ngày (hoặc cố tình spam tiếp khi đang bị cảnh báo) ⇒ gửi thẻ "Đã dùng hết 30/30 câu hỏi hôm nay" + khóa thanh nhập.
     */
    fun submitQuestion(rawQuestionText: String, bypassDuplicateCheck: Boolean = false) {
        val trimmedText = rawQuestionText.trim()
        val currentAttachmentPath = _attachedFile.value?.localPath

        if (trimmedText.isEmpty() && currentAttachmentPath.isNullOrBlank()) {
            _guardAlert.value = GuardAlertState(
                type = GuardAlertType.BLOCKED_CONTENT,
                title = "Chưa nhập câu hỏi",
                message = "Vui lòng nhập nội dung câu hỏi hoặc đính kèm ảnh/PDF đề bài."
            )
            return
        }

        val now = System.currentTimeMillis()
        while (recentSubmitTimestamps.isNotEmpty() && now - recentSubmitTimestamps.first() > 10_000L) {
            recentSubmitTimestamps.removeFirst()
        }

        // 1. Nếu hệ thống đang bận phân tích câu hỏi/ảnh trước đó, bỏ qua click thừa để tránh gửi trùng
        if (_isBusy.value) {
            return
        }

        // 2. Chống click đúp (double-click debounce < 800ms)
        if (recentSubmitTimestamps.isNotEmpty() && now - recentSubmitTimestamps.last() < 800L) {
            return
        }

        // Trường hợp 1: Đã hết lượt hỏi hôm nay
        if (_quotaState.value.first <= 0 || _conversationQuotaExhausted.value) {
            viewModelScope.launch {
                val activeConvId = _conversationLocalId.value.takeIf { it > 0L }
                val maxQuota = _quotaState.value.second.takeIf { it > 0 } ?: AppConstants.Defaults.CHAT_PER_DAY
                val alreadyHasQuotaCard = messages.value.any {
                    it.content.startsWith(com.aistudymentor.data.repository.ChatRepositoryImpl.QUOTA_MESSAGE_PREFIX)
                }
                if (!alreadyHasQuotaCard || activeConvId == null) {
                    val convId = askQuestionUseCase.recordQuotaExceeded(activeConvId, maxQuota)
                    if (_conversationLocalId.value != convId) {
                        _conversationLocalId.value = convId
                    }
                }
                _conversationQuotaExhausted.value = true
                _quotaState.value = 0 to maxQuota
            }
            return
        }

        // Trường hợp 2: Gửi liên tục quá nhanh (spam thực sự: > 5 tin trong 10s)
        val isRapidSpam = recentSubmitTimestamps.size >= 5
        if (isRapidSpam) {
            rateLimitUntilMillis = now + 20_000L
            recentSubmitTimestamps.addLast(now)
            viewModelScope.launch {
                var activeConvId = _conversationLocalId.value.takeIf { it > 0L }
                // Nếu câu vừa spam đồng thời chứa từ chửi bậy và chưa có tin nhắn nào trong hội thoại, ghi luôn bong bóng bị che mờ trước
                if (activeConvId == null && AskQuestionUseCase.containsBlockedContent(trimmedText)) {
                    activeConvId = askQuestionUseCase.recordBlockedQuestion(null, trimmedText)
                }
                val convId = askQuestionUseCase.recordRateLimit(activeConvId, 20)
                if (_conversationLocalId.value != convId) {
                    _conversationLocalId.value = convId
                }
            }
            return
        }

        recentSubmitTimestamps.addLast(now)

        viewModelScope.launch {
            _busyMessage.value = "Đang phân tích câu hỏi…"
            _isBusy.value = true
            _guardAlert.value = null
            try {
                val activeConvId = _conversationLocalId.value.takeIf { it > 0L }

                // Bước 0: Kiểm tra câu hỏi trùng lặp ở câu đầu tiên của hội thoại (chỉ kiểm tra khi câu hỏi không vi phạm từ cấm)
                if (!bypassDuplicateCheck && !AskQuestionUseCase.containsBlockedContent(trimmedText)) {
                    val dupMatch = checkDuplicateQuestionUseCase(
                        conversationLocalId = activeConvId,
                        questionText = trimmedText,
                        localAttachmentPath = currentAttachmentPath
                    )
                    if (dupMatch != null) {
                        _duplicatePrompt.value = DuplicatePromptState(
                            matchedConversationLocalId = dupMatch.conversation.localId,
                            matchedTitle = dupMatch.conversation.title ?: trimmedText,
                            matchedSubject = dupMatch.conversation.subject,
                            matchedMessageCount = dupMatch.messageCount,
                            matchedHasBookmark = dupMatch.hasBookmark,
                            matchedUpdatedAt = dupMatch.conversation.updatedAt,
                            pendingQuestionText = trimmedText,
                            pendingAttachmentPath = currentAttachmentPath
                        )
                        return@launch
                    }
                }

                // Bước 1: Kiểm tra từ cấm & lưu câu hỏi vào Room (AskQuestionUseCase)
                val askResult = askQuestionUseCase(
                    conversationLocalId = activeConvId,
                    questionText = trimmedText,
                    localAttachmentPath = currentAttachmentPath
                )
                when (askResult) {
                    is AppResult.Error -> {
                        val msg = askResult.message
                        if (msg.startsWith(AskQuestionUseCase.BLOCKED_CONV_PREFIX)) {
                            val blockedConvId = msg.removePrefix(AskQuestionUseCase.BLOCKED_CONV_PREFIX).toLongOrNull()
                            if (blockedConvId != null && _conversationLocalId.value != blockedConvId) {
                                _conversationLocalId.value = blockedConvId
                            }
                        } else {
                            _guardAlert.value = GuardAlertState(
                                type = GuardAlertType.BLOCKED_CONTENT,
                                title = "Câu hỏi chưa được gửi",
                                message = msg
                            )
                        }
                        return@launch
                    }
                    is AppResult.Success -> {
                        _attachedFile.value = null
                        val saved = askResult.data
                        if (_conversationLocalId.value != saved.conversationLocalId) {
                            _conversationLocalId.value = saved.conversationLocalId
                        }

                        // Bước 2: Gọi AI trả lời (hoặc giữ RECEIVED nếu đang offline) (GetAiAnswerUseCase)
                        val answerResult = getAiAnswerUseCase(
                            userMessageLocalId = saved.messageLocalId,
                            styleOverride = _selectedStyle.value,
                            forceOffline = isOffline.value
                        )
                        handleAiAnswerResult(answerResult)
                    }
                }
            } finally {
                _isBusy.value = false
                refreshQuota()
            }
        }
    }

    /** Người dùng chọn "Mở hội thoại cũ" ở hộp thoại `#m-dup`. */
    fun onDuplicateOpenOld(matchedConversationLocalId: Long) {
        val currentId = _conversationLocalId.value
        _duplicatePrompt.value = null
        viewModelScope.launch {
            if (currentId > 0L && currentId != matchedConversationLocalId) {
                checkDuplicateQuestionUseCase.resolveOpenOldConversation(currentId)
            }
            _attachedFile.value = null
            _conversationLocalId.value = matchedConversationLocalId
            _toastMessage.emit("Đã mở lại hội thoại cũ")
        }
    }

    /** Người dùng chọn "Vẫn hỏi hội thoại mới" ở hộp thoại `#m-dup`. */
    fun onDuplicateContinueNew() {
        val prompt = _duplicatePrompt.value ?: return
        _duplicatePrompt.value = null
        val currentId = _conversationLocalId.value
        viewModelScope.launch {
            if (currentId > 0L) {
                checkDuplicateQuestionUseCase.resolveContinueCurrentConversation(currentId)
                syncPendingMessagesInCurrentConversation()
            } else if (prompt.pendingQuestionText.isNotEmpty() || !prompt.pendingAttachmentPath.isNullOrBlank()) {
                submitQuestion(
                    rawQuestionText = prompt.pendingQuestionText,
                    bypassDuplicateCheck = true
                )
            }
        }
    }

    /** Gửi lại 1 tin nhắn user đang ở trạng thái `RECEIVED` hoặc `FAILED`. */
    fun retryMessage(messageLocalId: Long) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _busyMessage.value = "Đang phân tích câu hỏi…"
            _isBusy.value = true
            _guardAlert.value = null
            try {
                val result = getAiAnswerUseCase(
                    userMessageLocalId = messageLocalId,
                    styleOverride = _selectedStyle.value,
                    forceOffline = isOffline.value
                )
                handleAiAnswerResult(result)
            } finally {
                _isBusy.value = false
                refreshQuota()
            }
        }
    }

    /** Tự động gửi toàn bộ tin nhắn `RECEIVED` đang chờ trong hội thoại hiện tại. */
    fun syncPendingMessagesInCurrentConversation() {
        if (_isBusy.value) return
        val pendingList = messages.value.filter {
            it.sender == "user" &&
                it.requestState == AppConstants.RequestState.RECEIVED
        }
        if (pendingList.isEmpty()) return

        viewModelScope.launch {
            _isBusy.value = true
            try {
                for (pendingMsg in pendingList) {
                    val res = getAiAnswerUseCase(
                        userMessageLocalId = pendingMsg.localId,
                        styleOverride = _selectedStyle.value,
                        forceOffline = isOffline.value
                    )
                    handleAiAnswerResult(res)
                }
            } finally {
                _isBusy.value = false
                refreshQuota()
            }
        }
    }

    /** Cải thiện câu trả lời AI: "Giải thích thêm" hoặc "Ngắn gọn hơn" (F11). */
    fun improveAnswer(aiMessageLocalId: Long, mode: String) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                when (val result = improveAnswerUseCase(aiMessageLocalId, mode)) {
                    is AppResult.Success -> {
                        val label = if (mode == ImproveAnswerUseCase.MODE_SHORTER) {
                            "Đã rút gọn lời giải"
                        } else {
                            "Đã bổ sung giải thích chi tiết hơn"
                        }
                        _toastMessage.emit(label)
                    }
                    is AppResult.Error -> {
                        handleErrorAlert(result.code, result.message)
                    }
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    /** Bật / tắt Bookmark cho 1 câu trả lời AI (F18). */
    fun toggleMessageBookmark(messageLocalId: Long) {
        viewModelScope.launch {
            when (val res = observeMessagesUseCase.toggleMessageBookmark(messageLocalId)) {
                is AppResult.Success -> {
                    val text = if (res.data) "Đã lưu câu trả lời vào Bookmark" else "Đã bỏ lưu Bookmark"
                    _toastMessage.emit(text)
                }
                is AppResult.Error -> _toastMessage.emit(res.message)
            }
        }
    }

    /** Bật / tắt yêu thích (`is_favorite`) cho cả hội thoại trên thanh công cụ. */
    /** Người dùng sửa tên chủ đề ở header. Thành công ⇒ tên được khoá (AI không ghi đè); lỗi ⇒ báo lý do bằng toast. */
    fun renameConversation(newTitle: String) {
        val convId = _conversationLocalId.value
        if (convId <= 0L) return
        viewModelScope.launch {
            when (val result = renameConversationUseCase(convId, newTitle)) {
                is AppResult.Success -> _toastMessage.emit("Đã đổi tên chủ đề")
                is AppResult.Error -> _toastMessage.emit(result.message)
            }
        }
    }

    /** Nút "AI gợi ý tên": trả tên gợi ý từ cả hội thoại (chưa lưu) hoặc `null` + toast lý do khi lỗi / offline. */
    suspend fun suggestConversationTitle(): String? {
        val convId = _conversationLocalId.value
        if (convId <= 0L) return null
        return when (val result = suggestConversationTitleUseCase(convId)) {
            is AppResult.Success -> result.data
            is AppResult.Error -> { _toastMessage.emit(result.message); null }
        }
    }

    fun toggleConversationFavorite() {
        val convId = _conversationLocalId.value
        if (convId <= 0L) return
        viewModelScope.launch {
            when (val res = observeMessagesUseCase.toggleConversationFavorite(convId)) {
                is AppResult.Success -> {
                    val text = if (res.data) "Đã đánh dấu hội thoại yêu thích" else "Đã bỏ đánh dấu hội thoại"
                    _toastMessage.emit(text)
                }
                is AppResult.Error -> _toastMessage.emit(res.message)
            }
        }
    }

    private val _navigateToQuiz = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    val navigateToQuiz: SharedFlow<Long> = _navigateToQuiz.asSharedFlow()

    /** Chip "Bạn muốn luyện gì?": AI rút trọng tâm từ cả hội thoại; lỗi / offline ⇒ rỗng. */
    suspend fun loadPracticeFocusSuggestions(): List<String> =
        observeMessagesUseCase.suggestPracticeFocus(_conversationLocalId.value.coerceAtLeast(0L))

    /** Tạo bộ câu hỏi luyện tập tương tự từ hội thoại hiện tại (`#m-practice-sheet` — F16). */
    fun createPracticeFromConversation(
        count: Int,
        difficulty: String,
        questionTypes: List<String> = emptyList(),
        topic: String? = null,
        focus: String? = null
    ) {
        val convId = _conversationLocalId.value.coerceAtLeast(0L)

        viewModelScope.launch {
            _busyMessage.value = "Đang tạo câu hỏi, xin vui lòng đợi một chút…"
            _isBusy.value = true
            _guardAlert.value = null
            try {
                when (val result = observeMessagesUseCase.createPracticeFromConversation(convId, count, difficulty, questionTypes, topic, focus)) {
                    is AppResult.Success -> {
                        val quizLocalId = result.data
                        _toastMessage.emit("Đã tạo bộ $count câu hỏi luyện tập!")
                        _navigateToQuiz.emit(quizLocalId)
                    }
                    is AppResult.Error -> {
                        handleErrorAlert(result.code, result.message)
                    }
                }
            } finally {
                _isBusy.value = false
                _busyMessage.value = "Đang phân tích câu hỏi…"
                refreshQuota()
            }
        }
    }

    private suspend fun handleAiAnswerResult(result: AppResult<MessageEntity>) {
        when (result) {
            is AppResult.Success -> {
                // Trả lời chào hỏi tại chỗ (chủ đề "Trò chuyện") không cộng XP ⇒ không hiện thông báo +XP.
                val chitChat = com.aistudymentor.data.repository.ChatRepositoryImpl
                    .parseStructuredAiMessage(result.data.content).summary == "Trò chuyện"
                if (!chitChat) {
                    _toastMessage.emit("Nhận câu trả lời AI thành công (+${AppConstants.Xp.CHAT} XP)")
                }
            }
            is AppResult.Error -> {
                if (result.code == AppConstants.ErrorCode.NETWORK) {
                    _toastMessage.emit(result.message)
                } else if (result.code == AppConstants.ErrorCode.QUOTA_EXCEEDED) {
                    val activeConvId = _conversationLocalId.value.takeIf { it > 0L }
                    val maxQuota = _quotaState.value.second.takeIf { it > 0 } ?: AppConstants.Defaults.CHAT_PER_DAY
                    val convId = askQuestionUseCase.recordQuotaExceeded(activeConvId, maxQuota)
                    if (_conversationLocalId.value != convId) {
                        _conversationLocalId.value = convId
                    }
                    _conversationQuotaExhausted.value = true
                } else {
                    handleErrorAlert(result.code, result.message)
                }
            }
        }
    }

    /** Tiêu đề thẻ hết lượt, số lượt lấy từ hạn mức thật ([quotaState]) chứ không ghi cứng 30. */
    fun refreshStarterSuggestions() {
        viewModelScope.launch {
            val profile = accountRepository.observeProfile().firstOrNull()
            val titles = runCatching { observeMessagesUseCase.getRecentTitles(5) }.getOrDefault(emptyList())
            val day = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_YEAR)
            _starterSuggestions.value = com.aistudymentor.utils.StarterSuggestions.pick(profile?.subjects.orEmpty(), titles, day)
        }
    }

    private fun quotaExhaustedTitle(): String {
        val max = _quotaState.value.second.takeIf { it > 0 } ?: AppConstants.Defaults.CHAT_PER_DAY
        return "Đã dùng hết $max/$max câu hỏi hôm nay"
    }

    private fun handleErrorAlert(code: String, message: String) {
        when (code) {
            AppConstants.ErrorCode.QUOTA_EXCEEDED -> {
                _guardAlert.value = GuardAlertState(
                    type = GuardAlertType.QUOTA_EXCEEDED,
                    title = quotaExhaustedTitle(),
                    message = message
                )
            }
            AppConstants.ErrorCode.PAYMENT_REQUIRED -> {
                _guardAlert.value = GuardAlertState(
                    type = GuardAlertType.QUOTA_EXCEEDED,
                    title = "⚠️ Dịch vụ AI tạm ngừng",
                    message = "Hệ thống AI đang gặp sự cố thanh toán. Vui lòng thử lại sau hoặc liên hệ quản trị viên."
                )
            }
            AppConstants.ErrorCode.VALIDATION -> {
                _guardAlert.value = GuardAlertState(
                    type = GuardAlertType.BLOCKED_CONTENT,
                    title = "Câu hỏi chưa được gửi",
                    message = message
                )
            }
            else -> {
                _guardAlert.value = GuardAlertState(
                    type = GuardAlertType.BLOCKED_CONTENT,
                    title = "Không thể xử lý yêu cầu",
                    message = message
                )
            }
        }
    }

    /** Đọc danh sách câu hỏi luyện tập theo `quizLocalId` (phục vụ `PracticePlayFragment` — tuân thủ luật A1/A2). */
    suspend fun loadPracticeQuestions(quizLocalId: Long): List<QuestionEntity> =
        observeMessagesUseCase.getPracticeQuestions(quizLocalId)

    /** Lấy tên hiển thị của học sinh cho màn Kết quả tổng hợp (`#m-result`). */
    suspend fun loadStudentDisplayName(): String =
        observeMessagesUseCase.getStudentDisplayName()

    /** Đồng bộ ngay khi bấm nút "↻ Đồng bộ ngay" ở màn Kết quả tổng hợp (`#m-result`). */
    fun triggerManualSync() {
        observeMessagesUseCase.triggerManualSync()
    }

    /** Lưu câu hỏi/câu trả lời khó vào mục Đã đánh dấu (`bookmark = true`). */
    suspend fun saveDifficultQuestionToBookmark(
        questionText: String,
        correctAnswer: String,
        explanation: String
    ): AppResult<Long> = observeMessagesUseCase.saveDifficultQuestionToBookmark(
        conversationLocalId = _conversationLocalId.value.takeIf { it > 0L },
        questionText = questionText,
        correctAnswer = correctAnswer,
        explanation = explanation
    )

    /** Xin lại đáp án đúng và cách giải chi tiết từng bước từ AI khi bấm vào câu hỏi ở màn Xem lại kết quả. */
    suspend fun explainPracticeQuestionWithAi(
        questionText: String,
        correctAnswer: String,
        userAnswer: String,
        topic: String? = null,
        pregenExplanation: String? = null
    ): AppResult<String> = observeMessagesUseCase.explainPracticeQuestionWithAi(
        questionText = questionText,
        correctAnswer = correctAnswer,
        userAnswer = userAnswer,
        topic = topic,
        pregenExplanation = pregenExplanation
    )
}
