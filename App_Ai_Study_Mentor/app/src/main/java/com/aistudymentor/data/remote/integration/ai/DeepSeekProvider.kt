package com.aistudymentor.data.remote.integration.ai

import com.aistudymentor.utils.AppResult
import javax.inject.Inject
import javax.inject.Singleton

/**
 * API CHÍNH: DeepSeek chạy trên Vilao (giao thức OpenAI-compatible, `POST /v1/chat/completions`, Bearer key).
 * Câu hỏi CHỈ VĂN BẢN đi qua khung Koog ([KoogChatClient]); câu có ẢNH/PDF dùng lại đường truyền [OpenAiProvider]
 * (Koog vision sẽ bổ sung sau). Luôn tắt "suy nghĩ" của DeepSeek để giữ tốc độ.
 */
@Singleton
class DeepSeekProvider @Inject constructor(
    private val transport: OpenAiProvider,
    private val koog: KoogChatClient
) : IAiProvider {

    override val providerName: String = "deepseek"

    override suspend fun generate(
        request: AiRequestDto,
        apiKey: String,
        model: String,
        onDelta: (suspend (String) -> Unit)?
    ): AppResult<AiResultDto> {
        val targetModel = model.ifBlank { DEFAULT_MAIN_MODEL }
        // Có tệp đính kèm ⇒ cần đọc ảnh: tạm dùng đường truyền cũ (OpenAiProvider) cho tới khi làm Koog vision.
        if (request.attachmentBytes != null) {
            return transport.generate(request.copy(disableThinking = true), apiKey, targetModel, onDelta)
                .let { if (it is AppResult.Success) AppResult.Success(it.data.copy(provider = providerName)) else it }
        }
        // Luôn dùng streaming trực tiếp (1 lượt gọi) để chữ chảy ra ngay tức thì; bối cảnh hội thoại dài đã được
        // ConversationMemoryManager tóm tắt nền và ghép sẵn vào userPrompt.
        return when (val res = koog.stream(
            apiKey = apiKey.ifBlank { MAIN_KEY },
            systemPrompt = request.systemPrompt,
            userPrompt = request.userPrompt,
            modelId = targetModel,
            maxTokens = request.maxOutputTokens,
            disableThinking = true,
            onDelta = onDelta
        )) {
            is AppResult.Success -> AppResult.Success(
                AiResultDto(rawText = res.data, provider = providerName, model = targetModel)
            )
            is AppResult.Error -> res
        }
    }

    companion object {
        /** AI3 — trả lời chính (nhanh, rẻ). */
        const val DEFAULT_MAIN_MODEL = "deepseek-v4.1-flash"
        /** AI2 — tóm tắt / bộ nhớ hội thoại. */
        const val DEFAULT_MEMORY_MODEL = "deepseek-v4.1-flash-req"
        /** AI1 — xử lý nội dung tệp (văn bản sau OCR). */
        const val DEFAULT_CONTENT_MODEL = "deepseek-v4.1-flash"

        val MAIN_KEY: String get() = com.aistudymentor.BuildConfig.DEEPSEEK_KEY_MAIN
    }
}
