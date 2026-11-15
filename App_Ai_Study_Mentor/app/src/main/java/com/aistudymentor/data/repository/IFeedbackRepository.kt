package com.aistudymentor.data.repository

import com.aistudymentor.data.local.entity.FeedbackEntity
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.Flow

/**
 * [Bước 4 — Interface Repository] Hợp đồng dữ liệu của chức năng Phản hồi (F59; 06, Mục 5.1).
 * Chỉ khai báo chữ ký hàm — UseCase chỉ biết interface này, không biết lớp hiện thực.
 */
interface IFeedbackRepository {

    /**
     * Lưu phản hồi vào Room + xếp hàng backup. Viết được cả khi OFFLINE (không chờ server).
     * @return `local_id` của phản hồi vừa lưu.
     */
    suspend fun send(category: String, content: String): AppResult<Long>

    /** Phản hồi của tôi (kèm trạng thái, ghi chú của Admin), đọc từ Room. */
    fun observeMine(): Flow<List<FeedbackEntity>>
}
