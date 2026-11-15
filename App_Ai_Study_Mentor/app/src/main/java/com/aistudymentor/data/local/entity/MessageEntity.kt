package com.aistudymentor.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Bảng `messages` — câu hỏi của user và câu trả lời AI (F06–F15, F18; 06, Mục 6.1, 6.5). Người dùng chính: B.
 *
 * Thuộc 1 hội thoại (`conversation_local_id`, xóa hội thoại ⇒ xóa tin nhắn). Khi gửi lên server đổi thành `conversationUid`.
 * Sửa được `bookmark` ⇒ có `row_version`.
 */
@Entity(
    tableName = "messages",
    foreignKeys = [ForeignKey(
        entity = ConversationEntity::class,
        parentColumns = ["local_id"], childColumns = ["conversation_local_id"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [
        Index(value = ["conversation_local_id", "request_id"], unique = true),   // = UNIQUE(conversation_id, request_id) của ERD
        Index(value = ["conversation_local_id", "created_at"]),
        Index(value = ["uid"], unique = true),
        Index(value = ["bookmark"]),
        Index(value = ["request_state"])
    ]
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "local_id") val localId: Long = 0,

    val uid: String = UUID.randomUUID().toString(),

    @ColumnInfo(name = "conversation_local_id") val conversationLocalId: Long,

    /** `user` | `ai` */
    val sender: String,

    /** Nội dung Markdown (gồm các bước, khái niệm chính, lỗi thường gặp). */
    val content: String,

    /** Đường dẫn tệp trên Supabase Storage (`<authUid>/<uid>.<đuôi>`) — có sau khi SyncWorker upload. */
    @ColumnInfo(name = "image_url") val imageUrl: String? = null,

    /** Đánh dấu (F18). */
    val bookmark: Boolean = false,

    /** UUID, chỉ có ở tin nhắn của user. */
    @ColumnInfo(name = "request_id") val requestId: String? = null,

    /** `AppConstants.RequestState` — trạng thái CHỜ AI TRẢ LỜI (không liên quan backup). Chỉ tin nhắn của user. */
    @ColumnInfo(name = "request_state") val requestState: String? = null,

    @ColumnInfo(name = "created_at") val createdAt: Long,

    /** +1 khi đổi bookmark (R11). */
    @ColumnInfo(name = "row_version") val rowVersion: Int = 1,

    /** Chỉ có ở app: tệp ảnh/PDF trong bộ nhớ app, gửi thẳng cho AI; upload lên Storage khi backup. */
    @ColumnInfo(name = "local_attachment_uri") val localAttachmentUri: String? = null
)
