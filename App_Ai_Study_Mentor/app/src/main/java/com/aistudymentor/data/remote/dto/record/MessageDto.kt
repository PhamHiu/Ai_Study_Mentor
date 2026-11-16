package com.aistudymentor.data.remote.dto.record

import kotlinx.serialization.Serializable

/**
 * [Bước 1 — DTO] Phần `data` của loại `message` khi backup / tải về (05, Mục 5.3, 5.4).
 */
@Serializable
data class MessageDto(
    /** `uid` của hội thoại cha (`ConversationEntity.uid`). */
    val conversationUid: String,
    /** `user` | `ai` */
    val sender: String,
    val content: String,
    val imageUrl: String? = null,
    val bookmark: Boolean = false,
    val requestId: String? = null,
    /** ISO 8601 UTC */
    val createdAt: String
)
