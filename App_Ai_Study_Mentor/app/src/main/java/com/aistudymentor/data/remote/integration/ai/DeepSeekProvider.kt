package com.aistudymentor.data.remote.integration.ai

import com.aistudymentor.utils.AppResult
import javax.inject.Inject
import javax.inject.Singleton

/**
 * API CHÍNH: DeepSeek chạy trên Vilao (giao thức OpenAI-compatible, `POST /v1/chat/completions`, Bearer key).
 * Mọi câu (chữ hoặc kèm ảnh/PDF) đi qua đường truyền [OpenAiProvider]: stream chữ và đọc token từ gói `usage`.
 * Luôn tắt "suy nghĩ" của DeepSeek để giữ tốc độ.
 */
@Singleton
class DeepSeekProvider @Inject constructor(
    private val transport: OpenAiProvider
) : IAiProvider {

    override val providerName: String = "deepseek"

    override suspend fun generate(
        request: AiRequestDto,
        apiKey: String,
        model: String,
        onDelta: (suspend (String) -> Unit)?,
        baseUrl: String
    ): AppResult<AiResultDto> {
        val targetModel = model.ifBlank { DEFAULT_MAIN_MODEL }
        // Cùng đường truyền OpenAI-compatible cho mọi câu (có hay không có tệp đính kèm): vẫn stream chữ qua [onDelta],
        // và đọc được gói `usage` cuối ⇒ ai_usage_logs ghi đúng input_tokens / output_tokens (Koog stream không trả token).
        // Các lượt gần nhất của hội thoại đã được ConversationMemoryManager ghép sẵn vào userPrompt.
        // Luôn stream (kể cả Giải thích thêm / Ngắn gọn hơn không cần hiện chữ): câu dài không chạm readTimeout 20 s vì chữ về liên tục.
        return transport.generate(request.copy(disableThinking = true), apiKey.ifBlank { MAIN_KEY }, targetModel, onDelta ?: {}, baseUrl)
            .let { if (it is AppResult.Success) AppResult.Success(it.data.copy(provider = providerName)) else it }
    }

    companion object {
        /** AI3 — trả lời chính (nhanh, rẻ). */
        const val DEFAULT_MAIN_MODEL = "deepseek-v4.1-flash"
        /** AI1 — xử lý nội dung tệp (văn bản sau OCR). */
        const val DEFAULT_CONTENT_MODEL = "deepseek-v4.1-flash"

        val MAIN_KEY: String get() = com.aistudymentor.BuildConfig.DEEPSEEK_KEY_MAIN
    }
}
