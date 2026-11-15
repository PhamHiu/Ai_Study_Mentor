package com.aistudymentor.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.aistudymentor.data.local.entity.FeedbackEntity
import kotlinx.coroutines.flow.Flow

/** [Bước 3 — Dao] Truy vấn bảng `feedback`. Chỉ Repository dùng (luật A3). */
@Dao
interface FeedbackDao {

    /** Thêm phản hồi mới; trả `local_id`. */
    @Insert
    suspend fun insert(feedback: FeedbackEntity): Long

    @Query("SELECT * FROM feedback WHERE uid = :uid")
    suspend fun findByUid(uid: String): FeedbackEntity?

    /** Giai đoạn Đồng bộ: field server sở hữu (status, admin_note) luôn lấy theo server (06, Mục 6.4). */
    @Query("UPDATE feedback SET status = :status, admin_note = :adminNote WHERE uid = :uid")
    suspend fun updateServerFields(uid: String, status: String, adminNote: String?)

    /** Phản hồi của tôi, mới nhất trước. */
    @Query("SELECT * FROM feedback ORDER BY created_at DESC")
    fun observeAll(): Flow<List<FeedbackEntity>>
}
