package com.aistudymentor.usecase.chat

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Chữ AI đang chảy về (chưa lưu Room) của 1 câu hỏi — giao diện hiện thẻ trả lời tạm cho tới khi bản chính thức vào Room. */
data class StreamingAnswer(
    val conversationLocalId: Long,
    val userMessageLocalId: Long,
    val text: String
)

/**
 * Cầu nối tạm giữa [GetAiAnswerUseCase] (nhận chữ theo luồng) và giao diện chat. KHÔNG ghi Room từng đoạn: khi AI nói xong mới
 * lưu 1 lần như cũ (offline-first A4 không đổi). Bus chỉ giữ chữ tạm trong bộ nhớ.
 */
@Singleton
class AiStreamBus @Inject constructor() {

    private val _current = MutableStateFlow<StreamingAnswer?>(null)
    val current: StateFlow<StreamingAnswer?> = _current.asStateFlow()

    /** Hội thoại → thời điểm bắt đầu nhận chữ theo luồng gần nhất; adapter dùng để KHÔNG gõ chữ giả lần hai khi bản chính thức lưu xong. */
    private val streamStartedAt = java.util.concurrent.ConcurrentHashMap<Long, Long>()

    fun begin(conversationLocalId: Long, userMessageLocalId: Long) {
        streamStartedAt[conversationLocalId] = System.currentTimeMillis()
        _current.value = StreamingAnswer(conversationLocalId, userMessageLocalId, "")
    }

    fun append(delta: String) {
        val cur = _current.value ?: return
        _current.value = cur.copy(text = cur.text + delta)
    }

    /** Bậc AI lỗi giữa chừng và chuyển bậc kế ⇒ xóa chữ đã nhận để nhận lại từ đầu. */
    fun restart() {
        val cur = _current.value ?: return
        _current.value = cur.copy(text = "")
    }

    fun end() {
        _current.value = null
    }

    /** `true` nếu tin AI tạo lúc [createdAt] thuộc luồng stream gần nhất của hội thoại (≤ 3 phút) ⇒ không chạy hiệu ứng gõ chữ. */
    fun wasStreamed(conversationLocalId: Long, createdAt: Long): Boolean {
        val start = streamStartedAt[conversationLocalId] ?: return false
        return createdAt >= start - 1_000L && createdAt - start <= 180_000L
    }
}
