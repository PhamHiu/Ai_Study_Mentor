package com.aistudymentor.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Bảng `outbox` — DANH SÁCH BẢN GHI ĐANG CHỜ BACKUP lên server (06, Mục 6.1). Chỉ có ở app.
 *
 * - Mỗi bản ghi **tối đa 1 dòng** (`UNIQUE(entity, entity_uid)`).
 * - Dòng chỉ nói "bản ghi nào cần gửi"; nội dung được đọc từ Room LÚC GỬI (snapshot)
 *   ⇒ sửa nhiều lần khi offline thì chỉ gửi 1 lần với dữ liệu mới nhất.
 * - Gửi xong thì XÓA dòng ⇒ không còn dòng = "Đã đồng bộ".
 *
 * Không tạo dòng trực tiếp: luôn dùng [com.aistudymentor.data.local.dao.OutboxDao.enqueue].
 */
@Entity(
    tableName = "outbox",
    indices = [
        Index(value = ["entity", "entity_uid"], unique = true),   // 1 dòng / bản ghi
        Index(value = ["status", "created_at"])                   // SyncWorker lấy dòng PENDING theo thứ tự
    ]
)
data class OutboxEntity(
    /** Khóa cục bộ tự tăng. */
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "local_id") val localId: Long = 0,

    /** Loại dữ liệu: `AppConstants.SyncEntity.*` (profile, message, feedback…). */
    val entity: String,

    /** `uid` của bản ghi cần backup (`profile` dùng `user_uid`). */
    @ColumnInfo(name = "entity_uid") val entityUid: String,

    /** `row_version` mới nhất cần gửi (bảng chỉ thêm, không sửa: luôn 1). */
    @ColumnInfo(name = "queued_version") val queuedVersion: Int,

    /** `AppConstants.SyncState`: PENDING → SYNCING → (xóa dòng) | FAILED. */
    val status: String,

    /** Số lần thử lại khi server lỗi 5xx / trả RETRY. */
    @ColumnInfo(name = "retry_count") val retryCount: Int = 0,

    /** Lỗi gần nhất — hiện ở nút "Báo lỗi / Thử lại". */
    @ColumnInfo(name = "last_error") val lastError: String? = null,

    /** Thời điểm tạo (epoch millis UTC) — cùng loại thì gửi theo thứ tự này. */
    @ColumnInfo(name = "created_at") val createdAt: Long,

    /** Thời điểm cập nhật gần nhất (epoch millis UTC). */
    @ColumnInfo(name = "updated_at") val updatedAt: Long
)
