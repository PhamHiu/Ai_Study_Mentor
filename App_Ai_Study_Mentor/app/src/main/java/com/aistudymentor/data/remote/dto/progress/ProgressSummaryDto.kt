package com.aistudymentor.data.remote.dto.progress

import com.aistudymentor.data.remote.dto.history.SubjectCountDto
import kotlinx.serialization.Serializable

/**
 * Số liệu tiến độ tổng hợp từ Room, dùng được offline (06, Mục 5.1 và 6.1; F28–F31).
 * Độ chính xác = 100 × correctAnswers / totalAnswers, chỉ lấy lượt DONE đầu tiên mỗi quiz
 * (completedAt nhỏ nhất, hòa thì localId nhỏ nhất), xác định trên toàn lịch sử trước khi lọc kỳ.
 * Chỉ đếm đáp án selectedAnswer không null/rỗng sau trim; không tính dòng chỉ needRemember.
 * Không có đáp án thì UI hiển thị chưa có dữ liệu, không chia cho 0.
 * Thời gian ôn là thời gian làm lại quiz (D11), chưa đo thời gian đọc câu trả lời AI của F31.
 * Quy tắc đầy đủ nằm ở IProgressRepository; ProgressRepositoryImpl tổng hợp bằng truy vấn Room.
 */
@Serializable
data class ProgressSummaryDto(
    /** Tất cả câu hỏi user đã lưu, kể cả đang chờ / lỗi AI; không tính tin nhắn AI. */
    val totalQuestions: Long,
    val subjectCounts: List<SubjectCountDto>,
    /** Tất cả lượt DONE có completedAt trong khoảng, gồm cả làm lại, không phụ thuộc XP. */
    val completedAttempts: Long,
    /** Đáp án không rỗng thuộc lượt DONE đầu tiên mỗi quiz trong khoảng. */
    val totalAnswers: Long,
    /** Số đáp án đúng trong cùng tập totalAnswers. */
    val correctAnswers: Long,
    /** Tổng max(completedAt - startedAt, 0) của các lượt DONE sau lượt DONE đầu tiên mỗi quiz. */
    val reviewTimeMillis: Long,
    /** Theo ngày Việt Nam tăng dần; ngày không có hoạt động có thể không có phần tử. */
    val dailyActivity: List<DailyActivityDto>,
    /** Đáp án lượt DONE đầu tiên, cùng quy tắc với tổng độ chính xác. */
    val questionTypeAccuracy: List<QuestionTypeAccuracyDto> = emptyList(),
    /** XP thực trong ledger thuộc [from, until), không lấy tổng XP cache hoặc XP dự kiến. */
    val totalXp: Long = 0,
    /** Kỳ lịch ngay trước; null với Tất cả hoặc implementation chưa hỗ trợ baseline. */
    val previousPeriod: ProgressBaselineDto? = null
) {
    @Serializable
    data class QuestionTypeAccuracyDto(val questionType: String, val totalAnswers: Long, val correctAnswers: Long)
    /** Ngày Việt Nam yyyy-MM-dd; đáp án chỉ từ lượt đầu, thời gian từ lượt làm lại, như tổng hợp ở trên. */
    @Serializable
    data class DailyActivityDto(
        val date: String,
        val questionCount: Long,
        val totalAnswers: Long,
        val correctAnswers: Long,
        val reviewTimeMillis: Long
    )
}
