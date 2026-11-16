package com.aistudymentor.data.remote.dto.progress

import com.aistudymentor.data.remote.dto.history.SubjectCountDto
import kotlinx.serialization.Serializable

/**
 * Số liệu tiến độ tổng hợp từ Room, dùng được offline (06, Mục 5.1 và 6.1; F28–F31).
 * Độ chính xác = correctAnswers / totalAnswers; không có đáp án thì UI hiển thị chưa có dữ liệu.
 * Chỉ tính đáp án của attempt DONE. Thời gian ôn theo thiết kế hiện tại là thời gian làm lại quiz,
 * không phải thời gian đọc câu trả lời AI (06, Mục 6.1 — quiz_attempts, D11).
 */
@Serializable
data class ProgressSummaryDto(
    /** Tất cả câu hỏi user đã lưu, kể cả đang chờ / lỗi AI; không tính tin nhắn AI. */
    val totalQuestions: Long,
    val subjectCounts: List<SubjectCountDto>,
    val completedAttempts: Long,
    val totalAnswers: Long,
    val correctAnswers: Long,
    /** Tổng max(completedAt - startedAt, 0) của các lượt DONE sau lượt DONE đầu tiên mỗi quiz. */
    val reviewTimeMillis: Long,
    /** Theo ngày Việt Nam tăng dần; ngày không có hoạt động có thể không có phần tử. */
    val dailyActivity: List<DailyActivityDto>
) {
    /** Dữ liệu cho biểu đồ; date là yyyy-MM-dd tại Asia/Ho_Chi_Minh, không phải timestamp UTC. */
    @Serializable
    data class DailyActivityDto(
        val date: String,
        val questionCount: Long,
        val totalAnswers: Long,
        val correctAnswers: Long,
        val reviewTimeMillis: Long
    )
}
