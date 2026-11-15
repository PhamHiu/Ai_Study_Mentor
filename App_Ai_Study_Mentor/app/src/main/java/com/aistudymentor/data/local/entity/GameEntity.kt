package com.aistudymentor.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Bảng `games` — 1 game do AI sinh (F21–F23, F46; 06, Mục 6.1). Người dùng chính: C.
 *
 * App tự tạo ⇒ `local_id` + `uid`. Game / quiz / câu hỏi KHÔNG sửa sau khi tạo ⇒ backup 1 lần trọn gói (loại `game`),
 * không có `row_version`.
 */
@Entity(
    tableName = "games",
    indices = [
        Index(value = ["uid"], unique = true),
        Index(value = ["created_at"]),
        Index(value = ["conversation_local_id"])
    ]
)
data class GameEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "local_id") val localId: Long = 0,

    val uid: String = UUID.randomUUID().toString(),

    /** Hội thoại nguồn — chỉ có khi `game_mode = PRACTICE`. Không đặt khóa ngoại cứng (xóa hội thoại vẫn giữ game). */
    @ColumnInfo(name = "conversation_local_id") val conversationLocalId: Long? = null,

    /** `AppConstants.GameMode`: STANDARD | EXAM | PRACTICE */
    @ColumnInfo(name = "game_mode") val gameMode: String,

    val topic: String? = null,

    @ColumnInfo(name = "created_at") val createdAt: Long
)
