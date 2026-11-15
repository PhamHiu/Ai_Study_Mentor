package com.aistudymentor.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * Bảng `conversation_summary` — tóm tắt 1 hội thoại (06, Mục 6.1). Người dùng chính: B.
 *
 * Dùng để: kiểm tra câu hỏi trùng (luôn chứa đề bài gốc) và làm ngữ cảnh gửi AI.
 * Chỉ có khóa cục bộ: được gửi KÈM loại `conversation` khi đồng bộ.
 */
@Entity(
    tableName = "conversation_summary",
    foreignKeys = [ForeignKey(
        entity = ConversationEntity::class,
        parentColumns = ["local_id"], childColumns = ["conversation_local_id"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class ConversationSummaryEntity(
    /** Mỗi hội thoại 1 dòng tóm tắt. */
    @PrimaryKey @ColumnInfo(name = "conversation_local_id") val conversationLocalId: Long,

    /** Luôn chứa đề bài gốc; cập nhật sau mỗi câu trả lời AI. */
    val summary: String,

    @ColumnInfo(name = "updated_at") val updatedAt: Long
)
