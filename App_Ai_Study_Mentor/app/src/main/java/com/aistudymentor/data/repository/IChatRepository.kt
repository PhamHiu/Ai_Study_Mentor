package com.aistudymentor.data.repository

import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.remote.integration.ai.AiAnswerDto
import com.aistudymentor.data.remote.integration.ai.AiQuestionDto
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.Flow

/** Thông tin tệp ảnh / PDF đã được kiểm tra và sao chép vào bộ nhớ riêng của app. */
data class AttachedFileInfo(
    val localPath: String,
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String
)

/** Câu hỏi cũ đã có lời giải gần giống câu hỏi mới ([findSimilarAnswered]). */
data class SimilarAnswered(
    val question: String,
    val conversationLocalId: Long,
    val answer: AiAnswerDto,
    val similarity: Float,
    val numbersMatch: Boolean
)

/** Kết quả phát hiện hội thoại trùng lặp ngữ nghĩa trong lịch sử (`conversation_summary` — Cosine Similarity >= 85%). */
data class DuplicateConversationMatch(
    val conversation: ConversationEntity,
    val messageCount: Int,
    val hasBookmark: Boolean,
    val similarityScore: Float = 1.0f
)

/** Kết quả lưu câu hỏi của học sinh vào Room (`request_state = RECEIVED`). */
data class SavedQuestionResult(
    val conversationLocalId: Long,
    val messageLocalId: Long,
    val isNewConversation: Boolean
)

/**
 * [Bước 4 — Interface Repository] Quản lý hội thoại, tin nhắn, tệp đính kèm và tóm tắt (06, Mục 5.1; Chủ: B).
 *
 * Tuân thủ luật A3, A4:
 * - Mọi thao tác đều **ghi Room trước**, xếp hàng `outbox` trong cùng 1 transaction rồi gọi `SyncScheduler.enqueue()`.
 * - UI luôn đọc dữ liệu qua `Flow` từ Room ([observeMessages], [observeConversation]).
 */
interface IChatRepository {

    /** Theo dõi danh sách hội thoại mới cập nhật trước. */
    fun observeConversations(): Flow<List<ConversationEntity>>

    /** Theo dõi thông tin 1 hội thoại theo `local_id`. */
    fun observeConversation(conversationLocalId: Long): Flow<ConversationEntity?>

    /** Đọc 1 hội thoại theo `local_id`. */
    suspend fun getConversation(conversationLocalId: Long): ConversationEntity?

    /** Đọc tóm tắt hiện tại của hội thoại (`conversation_summary.summary`). */
    suspend fun getSummary(conversationLocalId: Long): String?

    /** Tên các hội thoại gần đây (mới cập nhật trước), dùng gợi ý câu hỏi mở đầu. */
    suspend fun getRecentTitles(limit: Int): List<String>

    /** Theo dõi danh sách tin nhắn của 1 hội thoại theo thứ tự thời gian tăng dần (luật A4). */
    fun observeMessages(conversationLocalId: Long): Flow<List<MessageEntity>>

    /** Đọc 1 tin nhắn theo `local_id`. */
    suspend fun getMessage(messageLocalId: Long): MessageEntity?

    /** Đếm số tin nhắn hiện có trong hội thoại. */
    suspend fun countMessages(conversationLocalId: Long): Int

    /** Danh sách tin nhắn `RECEIVED` đang chờ AI trả lời (dùng cho `SyncWorker`). */
    suspend fun getPendingUserMessages(): List<MessageEntity>

    /** Đưa các tin nhắn `PROCESSING` bị treo về lại `RECEIVED` (dùng ở đầu `SyncWorker`). */
    suspend fun resetStuckProcessingMessages()

    /**
     * Kiểm tra định dạng (JPG, PNG, PDF) và kích thước (< 5 MiB) rồi sao chép tệp vào bộ nhớ app (`filesDir/attachments`).
     */
    suspend fun saveAttachment(sourceUriString: String): AppResult<AttachedFileInfo>

    /**
     * Tìm hội thoại cũ có đề bài gốc trùng ngữ nghĩa (Cosine Similarity >= 85%) với [questionText]
     * trong `conversation_summary` (chạy được cả offline và online).
     */
    suspend fun findDuplicateConversation(
        questionText: String,
        excludeConversationLocalId: Long? = null
    ): DuplicateConversationMatch?

    /**
     * Semantic Caching: Tìm câu trả lời AI có sẵn trong Room nếu [questionText] có độ tương đồng
     * ngữ nghĩa (Cosine Similarity) >= 85% với câu hỏi đã được giải trước đó.
     */
    suspend fun findSemanticCachedAnswer(
        questionText: String,
        excludeConversationLocalId: Long? = null
    ): AiAnswerDto?

    /**
     * Tìm câu hỏi ĐÃ ĐƯỢC TRẢ LỜI giống nhất với [questionText] trong MỌI hội thoại (kể cả câu hỏi tiếp và hội thoại hiện tại).
     * Lọc nhanh bằng vector trên máy; [SimilarAnswered.numbersMatch] = số liệu/biểu thức trong 2 câu giống hệt (chặn nhầm
     * "2x²−7x+3" với "2x²−7x+5"). Trả `null` khi không có ứng viên đủ gần.
     */
    suspend fun findSimilarAnswered(questionText: String): SimilarAnswered?

    /** Gán hoặc xóa cờ `duplicate_of_local_id` cho hội thoại (06, Mục 9.2). */
    suspend fun setDuplicateOf(conversationLocalId: Long, duplicateOfLocalId: Long?)

    /** Xóa bản nháp hội thoại cục bộ khi người dùng chọn "Mở hội thoại cũ". */
    suspend fun deleteDraftConversation(conversationLocalId: Long)

    /**
     * Lưu câu hỏi của học sinh vào Room với `request_state = RECEIVED`.
     * Nếu [conversationLocalId] `<= 0` hoặc `null` thì tự tạo `ConversationEntity` mới trong cùng transaction.
     */
    suspend fun saveQuestion(
        conversationLocalId: Long?,
        questionText: String,
        localAttachmentPath: String?
    ): AppResult<SavedQuestionResult>

    /**
     * Cập nhật `request_state` của tin nhắn user (`PROCESSING`, `RECEIVED`, `FAILED`).
     * @param scheduleSync `true` khi mất mạng để `SyncScheduler` tự chạy lại khi có mạng.
     */
    suspend fun updateRequestState(
        messageLocalId: Long,
        requestState: String,
        scheduleSync: Boolean = false
    )

    /**
     * Giành quyền xử lý câu hỏi: đổi `RECEIVED`/`FAILED` ⇒ `PROCESSING` trong 1 lệnh. `false` ⇒ nơi khác (SyncWorker /
     * bấm lặp) đã nhận câu này, không gọi AI trùng / cộng XP đôi.
     */
    suspend fun claimForProcessing(messageLocalId: Long): Boolean

    /**
     * Lưu câu trả lời AI (`AiAnswerDto`), cập nhật trạng thái câu hỏi user sang `COMPLETED`,
     * cập nhật `conversations` (môn học, tiêu đề, `updated_at`, `row_version + 1`), cập nhật `conversation_summary`,
     * cộng **+5 XP** (`xp_ledger` + `users.total_xp`) và xếp hàng `outbox` trong CÙNG 1 transaction Room (06, Mục 9.2).
     *
     * Dùng chung lõi ghi XP của D (mốc cấu hình, streak, mở thưởng); UUID trả lời xác định từ UID câu hỏi.
     * Gọi lại/đồng thời trả cùng tin nhắn và không cộng thêm XP; lỗi ghi rollback toàn bộ.
     * @return tin nhắn AI đã lưu trong Room.
     */
    suspend fun saveAiAnswerAndRewardXp(
        userMessageLocalId: Long,
        aiAnswer: AiAnswerDto,
        /** `false` cho trả lời chào hỏi tại chỗ: không cộng +5 XP (chống cày XP bằng tin chào). */
        rewardXp: Boolean = true
    ): AppResult<MessageEntity>

    /**
     * Lưu nội dung câu trả lời AI đã được cải thiện (F11 — `ImproveAnswerUseCase`) + cập nhật `outbox`.
     * @param appendAsExtra `true` ("Giải thích thêm"): giữ nguyên lời giải gốc, [improvedMarkdown] thành mục
     *   "Giải thích thêm" riêng · `false` ("Ngắn gọn hơn"): thay lời giải bằng [improvedMarkdown].
     */
    suspend fun saveImprovedAnswer(
        aiMessageLocalId: Long,
        improvedMarkdown: String,
        appendAsExtra: Boolean = false
    ): AppResult<MessageEntity>

    /**
     * Bật / tắt đánh dấu Bookmark (F18) cho 1 tin nhắn AI (tăng `row_version` + xếp hàng `outbox`).
     * @return trạng thái bookmark mới (`true` = đã lưu).
     */
    suspend fun toggleMessageBookmark(messageLocalId: Long): AppResult<Boolean>

    /**
     * Bật / tắt yêu thích (`is_favorite`) cho cả hội thoại + xếp hàng `outbox`.
     */
    suspend fun toggleConversationFavorite(conversationLocalId: Long): AppResult<Boolean>

    /**
     * Người dùng tự sửa tên chủ đề của hội thoại: ghi Room (`row_version + 1`) + khoá tên (AI không ghi đè nữa)
     * + xếp hàng `outbox` trong CÙNG 1 transaction rồi hẹn đồng bộ (luật A4).
     * @return tên đã chuẩn hóa (gộp khoảng trắng, tối đa `ConversationTopic.MAX_TITLE_LENGTH` ký tự).
     */
    suspend fun renameConversation(conversationLocalId: Long, newTitle: String): AppResult<String>

    /**
     * Lưu bộ câu hỏi luyện tập (`game_mode = PRACTICE`) tạo từ hội thoại hiện tại vào Room (`games`, `quizzes`, `questions`)
     * kèm `outbox` (`game`) trong 1 transaction.
     * @return `quizLocalId` vừa tạo.
     */
    suspend fun savePracticeFromChat(
        conversationLocalId: Long,
        topic: String,
        difficulty: String,
        questions: List<AiQuestionDto>
    ): AppResult<Long>

    /** Đọc danh sách câu hỏi của bộ luyện tập theo `quizLocalId` (phục vụ màn luyện tập). */
    suspend fun getPracticeQuestions(quizLocalId: Long): List<QuestionEntity>

    /** Lấy tên hiển thị của học sinh đang đăng nhập (mặc định `"Minh Anh"` nếu chưa đặt tên). */
    suspend fun getStudentDisplayName(): String

    /** Kích hoạt đồng bộ ngay lập tức (`SyncScheduler.enqueue()`) khi người dùng bấm "↻ Đồng bộ ngay". */
    fun triggerManualSync()

    /**
     * Lưu câu hỏi luyện tập khó kèm đáp án đúng và cách giải vào bộ ôn tập đã đánh dấu (`bookmark = true`)
     * trong hội thoại để học sinh xem lại bất cứ lúc nào ở mục "Ôn đã lưu".
     */
    suspend fun saveDifficultQuestionToBookmark(
        conversationLocalId: Long?,
        questionText: String,
        correctAnswer: String,
        explanation: String
    ): AppResult<Long>

    /**
     * Lưu thông báo chặn nội dung / gửi quá nhanh / hết lượt vào luồng tin nhắn của hội thoại (`#m-guard` — F44, F45)
     * để hiển thị trực tiếp trong `rvMessages` đúng như Prototype.
     *
     * @return `conversationLocalId` của hội thoại.
     */
    suspend fun saveGuardMessage(
        conversationLocalId: Long?,
        encodedContent: String
    ): Long
}
