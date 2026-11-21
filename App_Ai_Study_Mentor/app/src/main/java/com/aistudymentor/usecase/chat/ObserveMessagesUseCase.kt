package com.aistudymentor.usecase.chat

import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.repository.ChatRepositoryImpl
import com.aistudymentor.data.repository.IAiRepository
import com.aistudymentor.data.repository.IChatRepository
import com.aistudymentor.usecase.game.GameRules
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.ConversationTopic
import com.aistudymentor.utils.NetworkMonitor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import javax.inject.Inject

/**
 * [Bước 7 — UseCase] Theo dõi danh sách tin nhắn, thông tin hội thoại, trạng thái mạng,
 * đánh dấu Bookmark (F18), kiểm tra quota trong ngày và sinh bài luyện tập tương tự từ hội thoại
 * (F16; 06, Mục 5.2; Chủ: B).
 *
 * Tuân thủ luật A2, A4, A7: ViewModel chỉ làm việc qua các UseCase trong `usecase/chat/`.
 */
class ObserveMessagesUseCase @Inject constructor(
    private val chatRepository: IChatRepository,
    private val aiRepository: IAiRepository,
    private val networkMonitor: NetworkMonitor
) {
    /** Theo dõi danh sách tin nhắn của hội thoại từ Room (luật A4). */
    operator fun invoke(conversationLocalId: Long): Flow<List<MessageEntity>> =
        chatRepository.observeMessages(conversationLocalId)

    /** Theo dõi thông tin hội thoại (tiêu đề, môn học, yêu thích, cờ trùng lặp). */
    fun observeConversation(conversationLocalId: Long): Flow<ConversationEntity?> =
        chatRepository.observeConversation(conversationLocalId)

    /** Đọc thông tin 1 hội thoại theo `localId`. */
    suspend fun getConversation(conversationLocalId: Long): ConversationEntity? =
        chatRepository.getConversation(conversationLocalId)

    /** Theo dõi trạng thái kết nối mạng thực tế từ [NetworkMonitor]. */
    fun observeOnlineState(): Flow<Boolean> = networkMonitor.isOnline

    /** Kiểm tra mạng tức thời. */
    fun isOnlineNow(): Boolean = networkMonitor.isOnlineNow()

    /** Bật / tắt đánh dấu Bookmark (F18) cho 1 câu trả lời AI. */
    suspend fun toggleMessageBookmark(messageLocalId: Long): AppResult<Boolean> =
        chatRepository.toggleMessageBookmark(messageLocalId)

    /** Bật / tắt đánh dấu yêu thích cho cả hội thoại. */
    suspend fun toggleConversationFavorite(conversationLocalId: Long): AppResult<Boolean> =
        chatRepository.toggleConversationFavorite(conversationLocalId)

    /** Trả về `(remaining, maxPerDay)` của quota hỏi AI hôm nay. */
    suspend fun getRemainingChatQuota(): Pair<Int, Int> {
        val (used, max) = aiRepository.getChatQuotaStatus()
        val remaining = (max - used).coerceAtLeast(0)
        return remaining to max
    }

    suspend fun countMessages(conversationLocalId: Long): Int = chatRepository.countMessages(conversationLocalId)

    suspend fun getRecentTitles(limit: Int): List<String> = chatRepository.getRecentTitles(limit)

    /** Rút 2–4 trọng tâm luyện tập từ CẢ hội thoại (cho chip "Bạn muốn luyện gì?"); lỗi / offline ⇒ danh sách rỗng. */
    suspend fun suggestPracticeFocus(conversationLocalId: Long): List<String> {
        val messages = chatRepository.observeMessages(conversationLocalId).firstOrNull().orEmpty()
            .filter { !ChatRepositoryImpl.isGuardMessage(it.content) }
        val transcript = buildTranscript(messages).takeLast(2500)
        if (transcript.isBlank()) return emptyList()
        return (aiRepository.suggestPracticeFocus(transcript) as? AppResult.Success)?.data.orEmpty()
    }

    /**
     * Sinh bộ câu hỏi luyện tập tương tự từ ngữ cảnh hội thoại hiện tại (`#m-practice-sheet` — F16)
     * và lưu vào bảng `games` / `quizzes` / `questions` (`game_mode = PRACTICE`).
     *
     * @param focus trọng tâm người học muốn luyện (chip AI gợi ý hoặc tự gõ) — ưu tiên hơn chủ đề chung của hội thoại.
     * @return `quizLocalId` vừa tạo.
     */
    suspend fun createPracticeFromConversation(
        conversationLocalId: Long,
        count: Int,
        difficulty: String,
        questionTypes: List<String> = emptyList(),
        topicOverride: String? = null,
        focus: String? = null
    ): AppResult<Long> {
        val conv = chatRepository.getConversation(conversationLocalId)
        val summary = chatRepository.getSummary(conversationLocalId)
        val messages = chatRepository.observeMessages(conversationLocalId).firstOrNull().orEmpty()
            .filter { !ChatRepositoryImpl.isGuardMessage(it.content) }

        // Chủ đề: học sinh tự sửa ở PracticeSetupDialog > tiêu đề AI đặt cho hội thoại > câu hỏi đầu (không phải ảnh trống)
        val firstRealQuestion = messages
            // Bỏ câu AI đã từ chối (FAILED) — không dùng nội dung bị chặn làm chủ đề luyện tập
            .firstOrNull {
                it.sender == ChatRepositoryImpl.SENDER_USER && it.content != ChatRepositoryImpl.ATTACHMENT_ONLY_QUESTION &&
                    it.requestState != AppConstants.RequestState.FAILED
            }
            ?.content?.trim()
        val topic = topicOverride?.trim()?.takeIf { it.isNotBlank() }
            ?: conv?.title?.takeIf { !ConversationTopic.isPlaceholderTitle(it) }
            ?: firstRealQuestion?.takeIf { it.isNotBlank() }
            ?: "Bài tập tương tự từ hội thoại"

        // AI đọc TOÀN BỘ diễn biến hội thoại (cả câu trả lời của AI) để câu hỏi bám sát nội dung đã học —
        // vd gửi ảnh Bác Hồ ⇒ AI trả lời "Chủ tịch Hồ Chí Minh" ⇒ câu hỏi luyện tập xoay quanh Bác Hồ.
        val transcript = buildTranscript(messages)
        val contextText = buildString {
            if (!conv?.subject.isNullOrBlank()) appendLine("Môn học: ${conv?.subject}")
            appendLine("Chủ đề học sinh muốn luyện tập: $topic")
            if (topicOverride.isNullOrBlank().not()) {
                appendLine("(Học sinh đã tự chọn chủ đề này — ưu tiên bám sát chủ đề, dùng hội thoại làm ngữ cảnh.)")
            }
            focus?.trim()?.takeIf { it.isNotBlank() }?.let {
                appendLine("TRỌNG TÂM học sinh muốn luyện: $it")
                appendLine("(Mọi câu hỏi PHẢI xoay quanh trọng tâm này, dùng hội thoại làm ngữ cảnh; không lặp lại nguyên văn câu học sinh đã hỏi.)")
            }
            if (transcript.isNotBlank()) {
                appendLine()
                appendLine("[Toàn bộ hội thoại giữa học sinh và AI]")
                appendLine(transcript)
            } else if (!summary.isNullOrBlank()) {
                appendLine("Tóm tắt hội thoại: ${ChatRepositoryImpl.unpackSummaryText(summary)}")
            }
            appendLine()
            append("Câu hỏi PHẢI kiểm tra đúng kiến thức đã trao đổi trong hội thoại trên (nhân vật, sự kiện, công thức, khái niệm…), không lạc sang chủ đề khác.")
        }

        val validCount = count.coerceIn(1, AppConstants.Defaults.MAX_QUESTIONS)
        val typesToGenerate = questionTypes.ifEmpty {
            listOf(
                AppConstants.QuestionType.MULTIPLE_CHOICE,
                AppConstants.QuestionType.FILL_BLANK,
                AppConstants.QuestionType.SHORT_ANSWER
            )
        }
        val genResult = aiRepository.generateQuestions(
            topic = topic,
            questionTypes = typesToGenerate,
            difficulty = difficulty,
            count = validCount,
            contextSummary = contextText,
            isPractice = true
        )

        return when (genResult) {
            is AppResult.Success -> chatRepository.savePracticeFromChat(
                conversationLocalId = conversationLocalId,
                topic = topic,
                difficulty = difficulty,
                // Bộ câu được mở bằng màn Game ⇒ quy đáp án trắc nghiệm về chữ cái A–D như Game
                questions = GameRules.normalizeChoiceAnswers(genResult.data)
            )
            is AppResult.Error -> genResult
        }
    }

    /** Đọc danh sách câu hỏi luyện tập theo `quizLocalId` (tuân thủ luật A1/A2/A7). */
    suspend fun getPracticeQuestions(quizLocalId: Long): List<QuestionEntity> =
        chatRepository.getPracticeQuestions(quizLocalId)

    /** Lấy tên hiển thị của học sinh đang đăng nhập. */
    suspend fun getStudentDisplayName(): String =
        chatRepository.getStudentDisplayName()

    /** Kích hoạt đồng bộ ngay lập tức. */
    fun triggerManualSync() {
        chatRepository.triggerManualSync()
    }

    /** Lưu câu hỏi khó kèm cách giải đúng vào mục Đã đánh dấu (`bookmark = true`). */
    suspend fun saveDifficultQuestionToBookmark(
        conversationLocalId: Long?,
        questionText: String,
        correctAnswer: String,
        explanation: String
    ): AppResult<Long> =
        chatRepository.saveDifficultQuestionToBookmark(
            conversationLocalId = conversationLocalId,
            questionText = questionText,
            correctAnswer = correctAnswer,
            explanation = explanation
        )

    /**
     * Xem lại câu trả lời chi tiết và cách giải từng bước từ AI cho 1 câu hỏi trong bài luyện tập.
     * Tối ưu tốc độ phản hồi (timeout 4.5s + tổng hợp bước giải chi tiết tức thì nếu mạng chậm).
     */
    suspend fun explainPracticeQuestionWithAi(
        questionText: String,
        correctAnswer: String,
        userAnswer: String,
        topic: String? = null,
        pregenExplanation: String? = null
    ): AppResult<String> {
        // Ghim MÔN theo chủ đề bộ đề: nếu không nói rõ, AI tự đoán môn từ câu hỏi ngắn và dễ giải nhầm
        // kiểu môn khác (vd câu Toán bị giải theo lối Văn). Chủ đề + lời giải gốc neo đúng môn.
        val prompt = buildString {
            if (!topic.isNullOrBlank()) {
                appendLine("Đây là câu hỏi LUYỆN TẬP thuộc chủ đề: ${topic.trim()}.")
                appendLine("Xác định đúng môn học của chủ đề này và giải thích theo đúng đặc thù môn đó: " +
                    "môn tự nhiên (Toán/Lý/Hóa/Sinh) trình bày từng bước phép biến đổi và công thức; " +
                    "môn xã hội (Văn/Sử/Địa/GDCD) trình bày theo đặc thù môn. TUYỆT ĐỐI không đổi sang môn khác.")
            }
            appendLine("Giải thích ngắn gọn, rõ ràng từng bước cách giải đúng cho câu hỏi sau:")
            appendLine("Câu hỏi: $questionText")
            appendLine("Đáp án đúng: $correctAnswer")
            if (userAnswer.isNotBlank()) {
                appendLine("Câu trả lời của học sinh: $userAnswer")
                appendLine("Hãy chỉ rõ vì sao '$correctAnswer' là đáp án đúng và các bước suy luận cụ thể.")
            }
            if (!pregenExplanation.isNullOrBlank()) {
                appendLine()
                appendLine("Lời giải gốc để bám sát (mở rộng cho dễ hiểu, KHÔNG đổi môn): ${pregenExplanation.trim()}")
            }
        }
        // Chủ đề đưa vào ngữ cảnh để prompt chatbot neo đúng môn ngay từ đầu.
        val summary = if (!topic.isNullOrBlank())
            "Giải thích chi tiết câu hỏi luyện tập thuộc chủ đề: ${topic.trim()}"
        else "Giải thích chi tiết câu hỏi luyện tập: $questionText"
        // 4,5s cũ quá ngắn ⇒ hầu như luôn rơi vào lời giải mẫu chung chung. Gemini 3.6 thường trả lời trong 1–5s.
        val res = kotlinx.coroutines.withTimeoutOrNull(EXPLAIN_TIMEOUT_MS) {
            aiRepository.ask(
                question = prompt,
                attachmentPath = null,
                conversationSummary = summary,
                styleOverride = AppConstants.ExplanationStyle.STEP_BY_STEP,
                // Dùng "AI số 3" (khóa CONTENT, hạn mức riêng) cho giải thích Luyện tập ⇒ nhanh, ít nghẽn khóa chat chính.
                useContentModel = true
            )
        }
        return when (res) {
            is AppResult.Success -> {
                val dto = res.data
                val fullExplanation = buildString {
                    if (dto.answer.isNotBlank()) {
                        appendLine(dto.answer.trim())
                    }
                    if (dto.steps.isNotEmpty()) {
                        appendLine()
                        dto.steps.forEachIndexed { idx, step ->
                            val clean = step.trim()
                            if (clean.startsWith("Bước", ignoreCase = true) || clean.startsWith("**Bước", ignoreCase = true)) {
                                appendLine("• $clean")
                            } else {
                                appendLine("• Bước ${idx + 1}: $clean")
                            }
                        }
                    }
                    if (dto.keyConcepts.isNotEmpty()) {
                        appendLine()
                        appendLine("💡 Công thức / Khái niệm cần nhớ:")
                        dto.keyConcepts.forEach { appendLine("• ${it.trim()}") }
                    }
                    if (dto.commonMistakes.isNotEmpty()) {
                        appendLine()
                        appendLine("⚠️ Lưu ý tránh nhầm lẫn:")
                        dto.commonMistakes.forEach { appendLine("• ${it.trim()}") }
                    }
                }.trim().ifBlank { buildFastStepByStepFallback(questionText, correctAnswer, userAnswer) }
                AppResult.Success(fullExplanation)
            }
            else -> AppResult.Success(buildFastStepByStepFallback(questionText, correctAnswer, userAnswer))
        }
    }

    /**
     * Ghép hội thoại thành văn bản cho AI đọc: "Học sinh: …" / "AI: …".
     * Giữ các lượt MỚI NHẤT trong giới hạn [TRANSCRIPT_MAX_CHARS] (câu trả lời AI dài thì cắt bớt) và luôn giữ lượt hỏi–đáp đầu
     * (thường chứa đề bài / nhân vật chính của hội thoại).
     */
    private fun buildTranscript(messages: List<MessageEntity>): String {
        val turns = messages.mapNotNull { msg ->
            if (msg.sender == ChatRepositoryImpl.SENDER_USER) {
                val hasFile = !msg.localAttachmentUri.isNullOrBlank() || msg.content == ChatRepositoryImpl.ATTACHMENT_ONLY_QUESTION
                val text = msg.content.trim().takeIf { it != ChatRepositoryImpl.ATTACHMENT_ONLY_QUESTION }.orEmpty()
                when {
                    hasFile && text.isNotBlank() -> "Học sinh: [gửi kèm ảnh/tài liệu] $text"
                    hasFile -> "Học sinh: [gửi ảnh/tài liệu, hỏi về nội dung trong ảnh]"
                    text.isNotBlank() -> "Học sinh: $text"
                    else -> null
                }
            } else {
                val parsed = ChatRepositoryImpl.parseStructuredAiMessage(msg.content)
                val body = buildString {
                    append(parsed.stepsMarkdown.trim())
                    if (parsed.extraExplain.isNotBlank()) append("\nGiải thích thêm: ").append(parsed.extraExplain.trim())
                    if (parsed.keyConcept.isNotBlank()) append("\nKhái niệm chính: ").append(parsed.keyConcept.trim())
                }.replace(Regex("\\s*\\n\\s*"), "\n").take(AI_TURN_MAX_CHARS)
                body.takeIf { it.isNotBlank() }?.let { "AI: $it" }
            }
        }
        if (turns.isEmpty()) return ""

        val head = turns.take(2)                       // lượt hỏi–đáp đầu tiên
        val picked = ArrayDeque<String>()
        var budget = TRANSCRIPT_MAX_CHARS - head.sumOf { it.length }
        for (turn in turns.drop(2).asReversed()) {     // thêm từ mới nhất về cũ
            if (turn.length > budget) break
            picked.addFirst(turn)
            budget -= turn.length
        }
        val skipped = turns.size - head.size - picked.size
        return buildString {
            head.forEach { appendLine(it) }
            if (skipped > 0) appendLine("… ($skipped lượt ở giữa được lược bớt) …")
            picked.forEach { appendLine(it) }
        }.trim()
    }

    private fun buildFastStepByStepFallback(
        questionText: String,
        correctAnswer: String,
        userAnswer: String
    ): String = buildString {
        // Không bịa "các bước giải" chung chung khi AI không trả lời được — nói rõ để học sinh bấm lại.
        appendLine("Chưa lấy được lời giải chi tiết từ AI (mạng chậm hoặc AI đang bận). Bạn thử lại sau ít giây nhé.")
        appendLine()
        if (userAnswer.isNotBlank()) appendLine("Câu trả lời của bạn: $userAnswer")
        append("Đáp án đúng: $correctAnswer")
    }

    private companion object {
        /** Thời gian chờ AI giải thích 1 câu luyện tập (đủ cho cả lượt chuyển sang OpenAI dự phòng nếu Gemini chậm). */
        const val EXPLAIN_TIMEOUT_MS = 30_000L
        /** Giới hạn độ dài hội thoại gửi kèm khi sinh câu hỏi (đủ ngữ cảnh mà không làm chậm AI). */
        const val TRANSCRIPT_MAX_CHARS = 6_000
        const val AI_TURN_MAX_CHARS = 1_200
    }
}
