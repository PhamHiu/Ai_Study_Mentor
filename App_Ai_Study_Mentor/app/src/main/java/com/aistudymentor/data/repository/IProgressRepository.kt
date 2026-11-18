package com.aistudymentor.data.repository

import com.aistudymentor.data.remote.dto.progress.ProgressSummaryDto
import kotlinx.coroutines.flow.Flow

/** Thống kê tiến độ từ Room, dùng được offline (06, Mục 5.1; F28–F31). Chủ: D. */
interface IProgressRepository {

    /**
     * Khoảng thời gian [fromMillis, untilMillis), epoch millis UTC; null ở mỗi đầu = không giới hạn.
     * Khi có cả hai mốc, fromMillis phải nhỏ hơn untilMillis.
     * Câu hỏi tính theo message.createdAt, chỉ sender=user (kể cả câu đang chờ/lỗi AI).
     * Chỉ dùng attempt DONE có completedAt. Xác định lượt DONE đầu tiên của mỗi quiz trên
     * TOÀN lịch sử: completedAt nhỏ nhất, hòa thì localId nhỏ nhất; sau đó mới lọc khoảng.
     * Độ chính xác chỉ lấy đáp án của lượt đầu này, không phụ thuộc isXpRewarded/xpEarned.
     * totalAnswers chỉ đếm selectedAnswer không null/rỗng sau trim; không tính dòng chỉ đánh dấu
     * needRemember hoặc câu bỏ trống. correctAnswers là số đáp án đúng trong cùng tập.
     * completedAttempts đếm tất cả lượt DONE trong khoảng, kể cả làm lại hoặc XP chưa chốt.
     * reviewTimeMillis cộng max(completedAt-startedAt, 0) của các lượt DONE sau lượt đầu.
     * reviewTimeMillis giữ nghĩa LÀM LẠI QUIZ (D11).
     * answerReviewTimeMillis (F31) hợp các khoảng đọc lại đã ghi của user hiện tại, cắt phần giao
     * với [fromMillis, untilMillis); chia theo ngày Việt Nam, không cộng khoảng chồng nhau.
     * Chỉ đo từ khi cài bản có F31, không suy ngược thời gian đọc từ XP hay lịch sử quiz.
     * Biểu đồ theo ngày Asia/Ho_Chi_Minh, dùng cùng quy tắc lượt đầu cho total/correctAnswers.
     * Không có dữ liệu trả số đếm 0 và danh sách rỗng; UI không hiển thị 0% khi mẫu số bằng 0.
     *
     * Nhận xét AI thuộc GetInsightsUseCase + IAiRepository, không gọi mạng ở repository này.
     */
    fun observeSummary(
        fromMillis: Long? = null,
        untilMillis: Long? = null
    ): Flow<ProgressSummaryDto>

    /**
     * Current và kỳ trước liền kề, cùng một snapshot Room ở implementation thật.
     * previousUntilMillis = fromMillis, mỗi khoảng [from, until). Không so sánh F31.
     * Mặc định giữ tương thích caller/implementation cũ: chỉ current, previousPeriod = null.
     * ProgressRepositoryImpl luôn override để cung cấp baseline nguyên tử, kể cả kỳ trước rỗng.
     */
    fun observePeriodSummary(
        fromMillis: Long, untilMillis: Long,
        previousFromMillis: Long, previousUntilMillis: Long
    ): Flow<ProgressSummaryDto> = observeSummary(fromMillis, untilMillis)
}
