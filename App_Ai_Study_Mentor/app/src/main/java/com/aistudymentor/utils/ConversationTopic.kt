package com.aistudymentor.utils

/**
 * Luật đặt TÊN / CHỦ ĐỀ của hội thoại Hỏi AI (F15–F20; Chủ: B). Toàn bộ là hàm thuần — không gọi Repository,
 * test được trên JVM (06, Mục 4.2: `utils/` không dùng Repository).
 *
 * Nguyên tắc:
 * 1. Tên chỉ được đặt SAU KHI AI trả lời, dựa trên chủ đề AI ghi cho cả câu hỏi lẫn câu trả lời — không lấy chữ
 *    người dùng gõ (câu bị chặn / thô tục / "Giải giúp mình đề bài…" khi chỉ gửi ảnh không bao giờ thành tên).
 * 2. Hỏi sang chủ đề khác trong cùng hội thoại ⇒ tên đổi theo; hỏi tiếp cùng chủ đề ⇒ giữ nguyên tên.
 * 3. Tên người dùng đã tự sửa ⇒ khoá, AI không bao giờ ghi đè. Cờ khoá được giấu ở đầu `conversation_summary`
 *    (cùng cách app giấu vector tương tự) nên không cần đổi bảng Room và đồng bộ lên server cùng summary.
 */
object ConversationTopic {

    /** Tên tạm của hội thoại chưa có câu trả lời AI. */
    const val TITLE_NEW = "Câu hỏi mới"
    const val TITLE_ATTACHMENT = "Câu hỏi từ ảnh/PDF"
    const val TITLE_GUARD = "Hội thoại mới"

    /** "Trò chuyện" = chủ đề AI ghi cho tin nhắn chào hỏi / không có nội dung học ⇒ coi như tên tạm. */
    const val TITLE_CHITCHAT = "Trò chuyện"

    private val PLACEHOLDER_TITLES = setOf(TITLE_NEW, TITLE_ATTACHMENT, TITLE_GUARD, TITLE_CHITCHAT)

    /** Độ dài tối đa của tên hiển thị (tự đặt hoặc do người dùng sửa). */
    const val MAX_TITLE_LENGTH = 60
    private const val AUTO_TITLE_LENGTH = 48

    /**
     * Ngưỡng độ giống (cosine 0..1) giữa chủ đề mới và tên hiện tại, dưới ngưỡng ⇒ coi là đổi chủ đề.
     * Khi AI đồng thời đổi sang MÔN khác thì chỉ cần giống ít hơn [SIMILARITY_IF_SUBJECT_CHANGED] là đổi tên.
     * Embedding là băm n-gram trên máy (không phải mô hình ngữ nghĩa) nên 2 ngưỡng đặt thấp để không đổi tên
     * liên tục khi chỉ hỏi sâu thêm cùng một bài.
     */
    const val SIMILARITY_SAME_TOPIC = 0.45f
    const val SIMILARITY_IF_SUBJECT_CHANGED = 0.70f

    private const val TITLE_LOCK_MARKER = "<!--AISM_TITLE_LOCKED-->"

    fun isPlaceholderTitle(title: String?): Boolean = title.isNullOrBlank() || title.trim() in PLACEHOLDER_TITLES

    // ── Chủ đề từ câu trả lời của AI ─────────────────────────────────────────

    /**
     * Chủ đề rút ra từ câu trả lời AI: ưu tiên dòng `[CHỦ ĐỀ: …]` ([suggestedTitle]); nếu AI không ghi thì lấy câu đầu có nghĩa
     * của phần trả lời ([answerText]). KHÔNG bao giờ dùng câu hỏi gốc của người dùng. Trả `null` nếu không có gì dùng được.
     */
    fun titleFromAnswer(suggestedTitle: String?, answerText: String): String? {
        cleanTitle(suggestedTitle)?.let { return it }
        val firstSentence = answerText.lineSequence()
            .map { cleanTitle(it.substringBefore('.').substringBefore('!').substringBefore('?')) }
            .firstOrNull { it != null && it.count(Char::isLetter) >= 8 }
        return firstSentence
    }

    /**
     * Có nên thay tên hiện tại bằng chủ đề mới của câu trả lời không.
     * @param topicSimilarity độ giống (0..1) giữa chủ đề mới và tên hiện tại do Repository tính; `null` = không tính được.
     * @param currentSubject / [newSubject] môn đã lưu / môn AI vừa ghi (mã chuẩn hoặc tên tự do; `OTHER` coi như chưa biết).
     */
    fun shouldReplaceTitle(
        currentTitle: String?,
        locked: Boolean,
        topicSimilarity: Float?,
        currentSubject: String?,
        newSubject: String?,
        turns: Int = 0
    ): Boolean {
        if (locked) return false
        if (isPlaceholderTitle(currentTitle)) return true
        val subjectChanged = isKnownSubject(currentSubject) && isKnownSubject(newSubject) &&
            !currentSubject!!.trim().equals(newSubject!!.trim(), ignoreCase = true)
        val similarity = topicSimilarity ?: return subjectChanged
        // Hội thoại đã dài (>= 3 lượt) có chủ đề chủ đạo ổn định: cần lệch xa hơn mới đổi tên, tránh nhảy theo 1 câu hỏi lẻ.
        val sameTopic = if (turns >= 3) SIMILARITY_SAME_TOPIC * 0.65f else SIMILARITY_SAME_TOPIC
        val threshold = if (subjectChanged) SIMILARITY_IF_SUBJECT_CHANGED else sameTopic
        return similarity < threshold
    }

    private fun isKnownSubject(subject: String?): Boolean =
        !subject.isNullOrBlank() && !subject.trim().equals(AppConstants.Subject.OTHER, ignoreCase = true)

    // ── Tên do người dùng sửa ────────────────────────────────────────────────

    /** Chuẩn hóa tên người dùng nhập: gộp khoảng trắng, cắt [MAX_TITLE_LENGTH]. Trả `null` nếu rỗng. */
    fun normalizeUserTitle(input: String): String? =
        input.replace(Regex("\\s+"), " ").trim().take(MAX_TITLE_LENGTH).trim().takeIf { it.isNotEmpty() }

    /** Summary đang ghi cờ "tên do người dùng đặt"? */
    fun isTitleLocked(rawSummary: String?): Boolean = rawSummary?.trimStart()?.startsWith(TITLE_LOCK_MARKER) == true

    /** Bỏ cờ khoá ở đầu summary (để đọc phần vector / nội dung như cũ). */
    fun stripTitleLock(rawSummary: String): String {
        val trimmed = rawSummary.trimStart()
        return if (trimmed.startsWith(TITLE_LOCK_MARKER)) trimmed.removePrefix(TITLE_LOCK_MARKER).trimStart() else rawSummary
    }

    /** Gắn (hoặc bỏ) cờ khoá vào đầu [rawSummary]. */
    fun withTitleLock(rawSummary: String, locked: Boolean): String {
        val body = stripTitleLock(rawSummary)
        return if (locked) "$TITLE_LOCK_MARKER\n$body" else body
    }

    // ── nội bộ ───────────────────────────────────────────────────────────────

    /** Làm sạch markdown / ký tự thừa, gộp khoảng trắng, cắt [AUTO_TITLE_LENGTH]. `null` nếu rỗng. */
    private fun cleanTitle(raw: String?): String? {
        val oneLine = raw.orEmpty()
            .replace(Regex("[#*_`>\\[\\]|]+"), " ")
            .replace(Regex("^\\s*(?:MÔN|ĐỘ KHÓ|CHỦ ĐỀ)\\s*:", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('-', '•', ':', ' ')
        if (oneLine.isEmpty()) return null
        return if (oneLine.length <= AUTO_TITLE_LENGTH) oneLine else oneLine.take(AUTO_TITLE_LENGTH - 3).trimEnd() + "..."
    }
}
