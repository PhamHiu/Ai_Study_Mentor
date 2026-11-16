package com.aistudymentor.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * Bảng `conversation_memories` — bộ nhớ có cấu trúc của 1 hội thoại do AI2 tóm tắt dần (không đồng bộ lên server).
 * `covered_until` = `created_at` của tin nhắn mới nhất đã được gộp vào bộ nhớ (chỉ ghi khi `memory_version` khớp ⇒ CAS).
 */
@Entity(
    tableName = "conversation_memories",
    foreignKeys = [ForeignKey(
        entity = ConversationEntity::class,
        parentColumns = ["local_id"], childColumns = ["conversation_local_id"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class ConversationMemoryEntity(
    @PrimaryKey @ColumnInfo(name = "conversation_local_id") val conversationLocalId: Long,
    @ColumnInfo(name = "memory_text") val memoryText: String,
    @ColumnInfo(name = "memory_version") val memoryVersion: Int,
    @ColumnInfo(name = "covered_until") val coveredUntil: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long
)
