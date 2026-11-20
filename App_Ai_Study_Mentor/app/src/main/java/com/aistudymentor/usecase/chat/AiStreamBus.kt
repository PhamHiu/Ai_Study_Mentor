package com.aistudymentor.usecase.chat

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** Chữ AI đang chảy về (chưa lưu Room) của 1 câu hỏi — giao diện hiện thẻ trả lời tạm cho tới khi bản chính thức vào Room. */
data class StreamingAnswer(
    val conversationLocalId: Long,
    val userMessageLocalId: Long,
    val text: String,
    /** Phong cách Từng bước AI đang dùng thật cho câu này ⇒ thẻ tạm chỉ hiện tới hết Bước 1, khớp bản lưu. */
    val stepMode: Boolean = false
)

/**
 * Cầu nối tạm giữa [GetAiAnswerUseCase] (nhận chữ theo luồng) và giao diện chat. KHÔNG ghi Room từng đoạn: khi AI nói xong mới
 * lưu 1 lần như cũ (offline-first A4 không đổi). Bus chỉ giữ chữ tạm trong bộ nhớ, **mỗi câu hỏi một luồng riêng**
 * (khóa = `userMessageLocalId`) ⇒ SyncWorker trả lời câu offline đúng lúc học sinh hỏi câu mới thì chữ không trộn vào nhau,
 * câu xong trước cũng không xóa luồng của câu kia.
 */
@Singleton
class AiStreamBus @Inject constructor() {

    private val _streams = MutableStateFlow<Map<Long, StreamingAnswer>>(emptyMap())
    /** Các luồng đang chạy, theo `userMessageLocalId`. */
    val streams: StateFlow<Map<Long, StreamingAnswer>> = _streams.asStateFlow()

    /** Hội thoại → thời điểm bắt đầu nhận chữ theo luồng gần nhất; adapter dùng để KHÔNG gõ chữ giả lần hai khi bản chính thức lưu xong. */
    private val streamStartedAt = java.util.concurrent.ConcurrentHashMap<Long, Long>()

    fun begin(conversationLocalId: Long, userMessageLocalId: Long, stepMode: Boolean = false) {
        streamStartedAt[conversationLocalId] = System.currentTimeMillis()
        _streams.update { it + (userMessageLocalId to StreamingAnswer(conversationLocalId, userMessageLocalId, "", stepMode)) }
    }

    fun append(userMessageLocalId: Long, delta: String) {
        _streams.update { all ->
            val cur = all[userMessageLocalId] ?: return@update all
            all + (userMessageLocalId to cur.copy(text = cur.text + delta))
        }
    }

    /** Bậc AI lỗi giữa chừng và chuyển bậc kế ⇒ xóa chữ đã nhận để nhận lại từ đầu. */
    fun restart(userMessageLocalId: Long) {
        _streams.update { all ->
            val cur = all[userMessageLocalId] ?: return@update all
            all + (userMessageLocalId to cur.copy(text = ""))
        }
    }

    fun end(userMessageLocalId: Long) {
        _streams.update { it - userMessageLocalId }
    }

    /** Bỏ các luồng của những câu hỏi đã có câu trả lời chính thức trên màn hình. */
    fun endAll(userMessageLocalIds: Collection<Long>) {
        if (userMessageLocalIds.isEmpty()) return
        _streams.update { it - userMessageLocalIds.toSet() }
    }

    /** Luồng mới nhất (câu hỏi gửi sau cùng) của hội thoại [conversationLocalId], hoặc `null`. */
    fun latestFor(all: Map<Long, StreamingAnswer>, conversationLocalId: Long): StreamingAnswer? =
        all.values.filter { it.conversationLocalId == conversationLocalId }.maxByOrNull { it.userMessageLocalId }

    /** `true` nếu tin AI tạo lúc [createdAt] thuộc luồng stream gần nhất của hội thoại (≤ 3 phút) ⇒ không chạy hiệu ứng gõ chữ. */
    fun wasStreamed(conversationLocalId: Long, createdAt: Long): Boolean {
        val start = streamStartedAt[conversationLocalId] ?: return false
        return createdAt >= start - 1_000L && createdAt - start <= 180_000L
    }
}
