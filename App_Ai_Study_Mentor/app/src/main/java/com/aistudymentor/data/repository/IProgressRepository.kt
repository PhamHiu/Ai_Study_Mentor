package com.aistudymentor.data.repository

import com.aistudymentor.data.remote.dto.progress.ProgressSummaryDto
import kotlinx.coroutines.flow.Flow

/** Thống kê tiến độ từ Room, dùng được offline (06, Mục 5.1; F28–F31). Chủ: D. */
interface IProgressRepository {

    /**
     * Khoảng thời gian [fromMillis, untilMillis), epoch millis UTC; null ở mỗi đầu = không giới hạn.
     * Khi có cả hai mốc, fromMillis phải nhỏ hơn untilMillis.
     * Câu hỏi tính theo message.createdAt; đáp án / thời gian ôn tính theo attempt.completedAt,
     * chỉ với attempt DONE. Phân biệt lượt đầu / làm lại trên toàn lịch sử, trước khi lọc khoảng.
     * Biểu đồ nhóm theo ngày Asia/Ho_Chi_Minh. Không có dữ liệu trả số đếm 0 và danh sách rỗng.
     *
     * Nhận xét AI thuộc GetInsightsUseCase + IAiRepository, không gọi mạng ở repository này.
     */
    fun observeSummary(
        fromMillis: Long? = null,
        untilMillis: Long? = null
    ): Flow<ProgressSummaryDto>
}
