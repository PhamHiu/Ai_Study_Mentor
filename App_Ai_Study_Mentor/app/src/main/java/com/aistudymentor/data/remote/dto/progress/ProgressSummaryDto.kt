package com.aistudymentor.data.remote.dto.progress

import com.aistudymentor.data.remote.dto.history.SubjectCountDto
import kotlinx.serialization.Serializable

/**
 * Số liệu tiến độ tổng hợp từ Room, dùng được offline (06, Mục 5.1 và 6.1; F28–F31).
 * Độ chính xác = 100 × correctAnswers / totalAnswers, chỉ lấy lượt DONE đầu tiên mỗi quiz
 * (completedAt nhỏ nhất, hòa thì localId nhỏ nhất), xác định trên toàn lịch sử trước khi lọc kỳ.
 * Chỉ đếm đáp án selectedAnswer không null/rỗng sau trim; không tính dòng chỉ needRemember.
 * Không có đáp án thì UI hiển thị chưa có dữ liệu, không chia cho 0.
 * F31 dùng answerReviewTimeMillis: thời gian nhìn thấy câu trả lời cũ, không trùng thời gian quiz.
 * reviewTimeMillis giữ nghĩa D11 làm lại quiz để tương thích dữ liệu/caller cũ.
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
    /** F31: hợp các khoảng đọc lại nhìn thấy trong kỳ, lưu cục bộ từ DB version 6. */
    val answerReviewTimeMillis: Long = 0,
    /** SUM XP thực trong ledger thuộc [from, until), không lấy users.total_xp hoặc XP dự kiến. */
    val totalXp: Long = 0,
    /** Kỳ lịch ngay trước; null với Tất cả hoặc implementation chưa cung cấp baseline. */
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
        val reviewTimeMillis: Long,
        /** F31 theo ngày Việt Nam, độc lập với reviewTimeMillis làm lại quiz. */
        val answerReviewTimeMillis: Long = 0
    )
}
