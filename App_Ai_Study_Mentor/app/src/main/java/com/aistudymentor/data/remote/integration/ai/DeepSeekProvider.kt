package com.aistudymentor.data.remote.integration.ai

import com.aistudymentor.utils.AppResult
import javax.inject.Inject
import javax.inject.Singleton

/**
 * API CHÍNH: DeepSeek chạy trên Vilao (giao thức OpenAI-compatible, `POST /v1/chat/completions`, Bearer key).
 * Dùng chung đường truyền với [OpenAiProvider] (đã có streaming SSE); chỉ khác định danh để ghi nhật ký / ngắt mạch.
 * DeepSeek không đọc ảnh ⇒ yêu cầu có tệp đính kèm do [AiGateway] chuyển thẳng sang ChatGPT dự phòng.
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
        onDelta: (suspend (String) -> Unit)?
    ): AppResult<AiResultDto> =
        transport.generate(request.copy(disableThinking = true), apiKey, model.ifBlank { DEFAULT_MAIN_MODEL }, onDelta)
            .let { res ->
                if (res is AppResult.Success) AppResult.Success(res.data.copy(provider = providerName)) else res
            }

    companion object {
        /** AI3 — trả lời chính (nhanh, rẻ). */
        const val DEFAULT_MAIN_MODEL = "deepseek-v4.1-flash"
        /** AI2 — tóm tắt / bộ nhớ hội thoại. */
        const val DEFAULT_MEMORY_MODEL = "deepseek-v4.1-flash-req"
        /** AI1 — xử lý nội dung tệp (văn bản sau OCR). */
        const val DEFAULT_CONTENT_MODEL = "deepseek-v4.1-flash-1017"

        val MAIN_KEY: String get() = com.aistudymentor.BuildConfig.DEEPSEEK_KEY_MAIN
    }
}
