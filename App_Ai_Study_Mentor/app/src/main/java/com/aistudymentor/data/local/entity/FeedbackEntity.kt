package com.aistudymentor.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.aistudymentor.utils.AppConstants
import java.util.UUID

/**
 * [Bước 3 — Entity] Bảng `feedback` — phản hồi của user gửi Admin (F59; 06, Mục 6.1 và 10).
 *
 * App tạo (`status = new`) rồi backup. `status`, `admin_note` do Admin đổi trên Web Admin,
 * tải về khi đồng bộ. Bảng chỉ thêm (không sửa phía app) ⇒ không có `row_version`, gửi với version 1.
 */
@Entity(tableName = "feedback", indices = [Index(value = ["uid"], unique = true)])
data class FeedbackEntity(
    /** Khóa cục bộ tự tăng (quy ước R4). */
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "local_id") val localId: Long = 0,

    /** UUID sinh ngay lúc tạo — định danh dùng chung với server, không bao giờ đổi (R4). */
    val uid: String = UUID.randomUUID().toString(),

    /** `AppConstants.FeedbackCategory.*` */
    val category: String,

    val content: String,

    /** `AppConstants.FeedbackStatus.*` — Admin đổi: processing | done. */
    val status: String = AppConstants.FeedbackStatus.NEW,

    /** Ghi chú / trả lời của Admin. */
    @ColumnInfo(name = "admin_note") val adminNote: String? = null,

    @ColumnInfo(name = "created_at") val createdAt: Long,

    @ColumnInfo(name = "updated_at") val updatedAt: Long
)
