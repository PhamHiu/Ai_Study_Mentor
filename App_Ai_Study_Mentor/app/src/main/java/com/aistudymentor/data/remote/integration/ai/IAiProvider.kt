package com.aistudymentor.data.remote.integration.ai

import com.aistudymentor.utils.AppResult

/**
 * Hợp đồng chung cho các nhà cung cấp AI (`DeepSeekProvider`, `OpenAiProvider` — 06, Mục 4.1, 12).
 *
 * Áp dụng nguyên lý Open/Closed (chữ O của SOLID): thêm nhà cung cấp mới chỉ cần thêm 1 class
 * hiện thực [IAiProvider] mà không sửa logic của `AiRepositoryImpl`.
 */
interface IAiProvider {

    /** Định danh lớp (`deepseek` | `openai`). `ai_usage_logs.provider` KHÔNG dùng tên này mà dùng `ai.<vị trí>_provider` (`AiGateway`). */
    val providerName: String

    /**
     * Gửi yêu cầu tới nhà cung cấp AI.
     * @param request nội dung system prompt, user prompt và tệp đính kèm (nếu có).
     * @param apiKey khóa API lấy từ cấu hình hoặc `BuildConfig` (bản debug).
     * @param model tên model cần gọi (vd `deepseek-v4.1-flash` hoặc `vgpt/gpt-6.1-sol`).
     * @param onDelta khác `null` ⇒ nhận chữ theo luồng (streaming) và gọi hàm này với từng đoạn chữ mới; kết quả cuối vẫn là toàn văn.
     * @param baseUrl gốc API kiểu OpenAI của vị trí AI (`ai.<vị trí>_base_url`, vd `https://api.vilao.ai/v1`).
     */
    suspend fun generate(
        request: AiRequestDto,
        apiKey: String,
        model: String,
        onDelta: (suspend (String) -> Unit)? = null,
        baseUrl: String
    ): AppResult<AiResultDto>
}
