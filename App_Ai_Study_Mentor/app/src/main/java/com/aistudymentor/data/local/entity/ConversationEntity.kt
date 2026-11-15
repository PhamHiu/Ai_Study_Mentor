package com.aistudymentor.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Bảng `conversations` — 1 hội thoại Hỏi AI (F15–F20, F46, F47; 06, Mục 6.1). Người dùng chính: B, D (lịch sử).
 *
 * App tự tạo ⇒ `local_id` + `uid` (R4). Sửa được (title, subject, is_favorite) ⇒ có `row_version` (R11).
 * Đồng bộ loại `conversation` (kèm `conversation_summary`).
 * KHÔNG ghi bằng `OnConflictStrategy.REPLACE`: REPLACE xóa dòng cũ ⇒ CASCADE xóa luôn tin nhắn (06, Mục 6.4).
 */
@Entity(
    tableName = "conversations",
    indices = [
        Index(value = ["uid"], unique = true),
        Index(value = ["updated_at"]),     // sắp xếp danh sách lịch sử
        Index(value = ["subject"])         // lọc theo môn (F19)
    ]
)
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "local_id") val localId: Long = 0,

    /** UUID sinh lúc tạo, dùng chung với server, không đổi (R4). */
    val uid: String = UUID.randomUUID().toString(),

    val title: String? = null,

    /** Môn AI nhận diện ở câu trả lời đầu (F08, F19). */
    val subject: String? = null,

    @ColumnInfo(name = "is_favorite") val isFavorite: Boolean = false,

    @ColumnInfo(name = "created_at") val createdAt: Long,

    @ColumnInfo(name = "updated_at") val updatedAt: Long,

    /** +1 mỗi lần sửa (R11). */
    @ColumnInfo(name = "row_version") val rowVersion: Int = 1,

    /** Chỉ có ở app: câu đầu kèm ảnh/PDF soạn offline bị phát hiện trùng hội thoại cũ ⇒ hiện popup (06, Mục 9.2). */
    @ColumnInfo(name = "duplicate_of_local_id") val duplicateOfLocalId: Long? = null
)
