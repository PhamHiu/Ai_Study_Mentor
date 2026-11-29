package com.aistudymentor.data.remote.integration.ai

import com.aistudymentor.data.remote.dto.ai.AiChatDoneDto
import com.aistudymentor.data.remote.dto.ai.AiChatRequestDto
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Kết quả đã giải mã thành công kèm [done] — log server đã ghi (`AiRepositoryImpl` lưu vào Room đúng `usageUid`).
 */
data class AiParsedOutcome<T>(
    val data: T,
    val done: AiChatDoneDto
)

/**
 * Cổng gọi AI QUA SERVER (document/project_structure/12). Server tự chọn model, chuyển dự phòng (429 / 5xx / timeout),
 * kiểm quota và ghi `ai_usage_logs`; app chỉ còn:
 * 1. Chuẩn bị tệp: ảnh ⇒ base64; PDF ⇒ ảnh trang 1 (server chỉ nhận ảnh).
 * 2. Giải mã bằng [parser]; sai cấu trúc ⇒ hỏi lại 1 lần với `preferFallback` (vị trí dự phòng), cùng `groupUid`
 *    với lần đầu ⇒ server gộp 1 dòng log ⇒ không mất thêm lượt.
 *
 * Chỉ `AiRepositoryImpl` được phép gọi lớp này.
 */
@Singleton
class AiGateway @Inject constructor(
    private val server: ServerAiClient,
    private val pdfRasterizer: PdfRasterizer
) {

    suspend fun <T> execute(
        feature: String,
        request: AiRequestDto,
        /** Các lô song song của 1 lần sinh câu hỏi dùng chung ⇒ 1 dòng log, 1 lượt quota. */
        groupUid: String? = null,
        onDelta: (suspend (String) -> Unit)? = null,
        onRestart: (suspend () -> Unit)? = null,
        parser: (String) -> T
    ): AppResult<AiParsedOutcome<T>> {
        var dto = toServerRequest(feature, request, groupUid)
        var lastError: AppResult.Error? = null
        for (preferFallback in listOf(false, true)) {
            when (val res = server.chat(dto.copy(preferFallback = preferFallback), onDelta ?: {}, onRestart ?: {})) {
                is AppResult.Error -> return res   // server đã tự thử cả vị trí dự phòng
                is AppResult.Success -> {
                    val parsed = runCatching { parser(res.data.text) }
                    if (parsed.isSuccess) return AppResult.Success(AiParsedOutcome(parsed.getOrThrow(), res.data))
                    val ex = parsed.exceptionOrNull()
                    if (ex is IllegalStateException && ex.message == "MODERATION_BLOCKED") {
                        return AppResult.Error(AppConstants.ErrorCode.VALIDATION, MODERATION_MESSAGE)
                    }
                    lastError = AppResult.Error(AppConstants.ErrorCode.AI_UNAVAILABLE, "AI trả dữ liệu sai cấu trúc: ${ex?.message}")
                    // Xóa chữ dở đã stream; lần hỏi lại gộp vào log của lần đầu
                    onRestart?.invoke()
                    dto = dto.copy(groupUid = dto.groupUid ?: res.data.usageUid)
                }
            }
        }
        return lastError!!
    }

    private fun toServerRequest(feature: String, request: AiRequestDto, groupUid: String?): AiChatRequestDto {
        var bytes = request.attachmentBytes
        var mime = request.attachmentMimeType
        var prompt = request.userPrompt
        if (bytes != null && mime == "application/pdf") {
            val page = pdfRasterizer.firstPageJpeg(bytes)
            bytes = page
            mime = if (page != null) "image/jpeg" else null
            if (page != null) prompt = "(Ảnh đính kèm là TRANG 1 của tệp PDF.)\n$prompt"
        }
        val isImage = bytes != null && mime?.startsWith("image/") == true
        return AiChatRequestDto(
            feature = feature,
            systemPrompt = request.systemPrompt,
            userPrompt = prompt,
            attachmentMimeType = if (isImage) mime else null,
            attachmentBase64 = if (isImage) Base64.getEncoder().encodeToString(bytes) else null,
            maxOutputTokens = request.maxOutputTokens,
            groupUid = groupUid
        )
    }

    companion object {
        const val MODERATION_MESSAGE = "Nội dung có từ ngữ không phù hợp với môi trường học tập. Hãy viết lại câu hỏi về bài học."
    }
}
