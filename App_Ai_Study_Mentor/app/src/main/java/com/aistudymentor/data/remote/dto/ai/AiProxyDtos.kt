package com.aistudymentor.data.remote.dto.ai

import com.aistudymentor.data.remote.dto.record.AiUsageLogDto
import kotlinx.serialization.Serializable

// AI qua server — khớp server DTOs/Ai/AiProxyDtos.cs (test hợp đồng S2-M6 của server tự so tên / kiểu / default).

/** Body `POST /api/v1/ai/chat`. App dựng prompt; server tự chọn model + khóa theo vị trí AI. */
@Serializable
data class AiChatRequestDto(
    /** `AppConstants.AiFeature` (trừ `image_gen`). */
    val feature: String,
    val systemPrompt: String = "",
    val userPrompt: String,
    /** Chỉ ảnh (`image/jpeg`, `image/png`…) — PDF được đổi sang ảnh trang 1 trước khi gửi. */
    val attachmentMimeType: String? = null,
    val attachmentBase64: String? = null,
    /** null ⇒ server dùng 2048. */
    val maxOutputTokens: Int? = null,
    /** true ⇒ server chỉ gọi vị trí dự phòng (câu trả lời trước sai cấu trúc). */
    val preferFallback: Boolean = false,
    /** Các lô song song của 1 lần sinh câu hỏi ⇒ server gộp 1 dòng log ⇒ 1 lượt quota. */
    val groupUid: String? = null
)

/** Sự kiện SSE `delta`. */
@Serializable
data class AiDeltaDto(val text: String)

/** Sự kiện SSE `done`: toàn văn + log server đã ghi (lưu Room đúng `usageUid`, không Outbox). */
@Serializable
data class AiChatDoneDto(val text: String, val usageUid: String, val usage: AiUsageLogDto)

/** Body `POST /api/v1/ai/image`. */
@Serializable
data class AiImageRequestDto(val prompt: String)

/** Kết quả `POST /api/v1/ai/image`. */
@Serializable
data class AiImageResultDto(val url: String, val usageUid: String, val usage: AiUsageLogDto)
