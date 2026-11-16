package com.aistudymentor.data.remote.integration.ai

import android.util.Log
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Kết quả đã giải mã JSON thành công kèm thông tin token để `AiRepositoryImpl` ghi `ai_usage_logs`.
 */
data class AiParsedOutcome<T>(
    val data: T,
    val rawResult: AiResultDto
)

/**
 * Điều phối gọi AI với thuật toán chuyển đổi dự phòng (Fallback Pattern):
 * **Bước 1: Gọi Gemini (API chính) trước ⇒ Bước 2: Kiểm tra kết quả (bắt lỗi 429, 500/503, timeout, sai JSON) ⇒ Bước 3: Tự động chuyển sang OpenAI / ChatGPT (API phụ)**
 * (06, Mục 4.1 — quy tắc G1, G3).
 *
 * Chỉ `AiRepositoryImpl` được phép gọi lớp này.
 */
@Singleton
class AiGateway @Inject constructor(
    private val geminiProvider: GeminiProvider,
    private val openAiProvider: OpenAiProvider,
    private val health: AiProviderHealth
) {

    /**
     * Thực thi thuật toán Fallback Pattern:
     * 1. Gọi [geminiProvider] trước.
     * 2. Nếu thành công và [parser] hợp lệ -> trả về kết quả ngay cho người dùng.
     *    Nếu gặp lỗi (HTTP 429 hết quota, 500/503 lỗi server, timeout, hoặc ngoại lệ) -> bắt lỗi (`try-catch`),
     *    ghi nhận `onFailedAttempt` và chuyển sang bước 3.
     * 3. Tự động chuyển sang gọi [openAiProvider] (ChatGPT dự phòng):
     *    - Nếu thành công -> log cảnh báo đã dùng API dự phòng và trả về kết quả cho người dùng.
     *    - Nếu cả 2 cùng lỗi -> trả về thông báo lỗi tổng thể.
     */
    suspend fun <T> executeWithFallback(
        request: AiRequestDto,
        geminiApiKey: String,
        geminiModel: String,
        openAiApiKey: String,
        openAiModel: String,
        onFailedAttempt: (suspend (provider: String, model: String, errorMsg: String) -> Unit)? = null,
        onDelta: (suspend (String) -> Unit)? = null,
        onRestart: (suspend () -> Unit)? = null,
        parser: (String) -> T
    ): AppResult<AiParsedOutcome<T>> {
        val primaryKey = geminiApiKey.ifBlank { GeminiProvider.DEFAULT_GOOGLE_GEMINI_KEY }
        val configuredModel = geminiModel.ifBlank { GeminiProvider.DEFAULT_GOOGLE_GEMINI_MODEL }
        // Thang bậc Gemini: model cấu hình → các model nhẹ (hạn mức riêng, nhanh) → OpenAI dự phòng.
        val geminiLadder = (listOf(configuredModel) + GEMINI_FALLBACK_MODELS).distinct()
        val fallbackKey = openAiApiKey.ifBlank { OpenAiProvider.DEFAULT_OPENAI_VILAO_KEY }
        val fallbackModel = openAiModel.ifBlank { OpenAiProvider.DEFAULT_OPENAI_VILAO_MODEL }

        var lastError: AppResult.Error? = null

        // ── Bước 1 & 2: Gọi API Chính (Gemini) trước và kiểm tra kết quả ──
        if (primaryKey.isNotBlank()) {
          for (primaryModel in geminiLadder) {
            if (health.isBlocked(AiProviderHealth.keyFor(geminiProvider.providerName, primaryModel))) {
                Log.i(TAG, "Bỏ qua Gemini $primaryModel (đang khóa do hết hạn mức / quá tải)")
                continue
            }
            try {
                when (val geminiRes = geminiProvider.generate(request, primaryKey, primaryModel, onDelta)) {
                    is AppResult.Success -> {
                        val parsed = runCatching { parser(geminiRes.data.rawText) }
                        if (parsed.isSuccess) {
                            return AppResult.Success(AiParsedOutcome(parsed.getOrThrow(), geminiRes.data))
                        } else {
                            val ex = parsed.exceptionOrNull()
                            if (ex is IllegalStateException && ex.message == "MODERATION_BLOCKED") {
                                return AppResult.Error(
                                    code = AppConstants.ErrorCode.VALIDATION,
                                    message = "Nội dung có từ ngữ không phù hợp với môi trường học tập. Hãy viết lại câu hỏi về bài học."
                                )
                            }
                            val errMsg = "Gemini trả dữ liệu sai cấu trúc: ${ex?.message}"
                            Log.w(TAG, "$errMsg -> Chuyển sang API dự phòng OpenAI (ChatGPT)")
                            onFailedAttempt?.invoke(geminiProvider.providerName, primaryModel, errMsg)
                            lastError = AppResult.Error(AppConstants.ErrorCode.AI_UNAVAILABLE, errMsg)
                        }
                    }
                    is AppResult.Error -> {
                        Log.w(
                            TAG,
                            "Gemini thất bại (code=${geminiRes.code}, http=${geminiRes.httpStatus}): ${geminiRes.message} -> Tự động chuyển sang OpenAI (ChatGPT)"
                        )
                        onFailedAttempt?.invoke(geminiProvider.providerName, primaryModel, geminiRes.message)
                        onRestart?.invoke()
                        lastError = geminiRes
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                val errMsg = "Ngoại lệ khi gọi Gemini: ${e.message}"
                Log.w(TAG, "$errMsg -> Tự động chuyển sang OpenAI (ChatGPT)")
                onFailedAttempt?.invoke(geminiProvider.providerName, primaryModel, errMsg)
                lastError = AppResult.Error(AppConstants.ErrorCode.AI_UNAVAILABLE, errMsg)
            }
          }
        }

        // ── Bước 3: Tự động chuyển sang gọi API Phụ (OpenAI / ChatGPT) ──
        if (fallbackKey.isNotBlank()) {
            try {
                when (val openAiRes = openAiProvider.generate(request, fallbackKey, fallbackModel, onDelta)) {
                    is AppResult.Success -> {
                        val parsed = runCatching { parser(openAiRes.data.rawText) }
                        if (parsed.isSuccess) {
                            Log.i(TAG, "Đã sử dụng thành công API dự phòng OpenAI ($fallbackModel) sau khi Gemini gặp sự cố.")
                            return AppResult.Success(AiParsedOutcome(parsed.getOrThrow(), openAiRes.data))
                        } else {
                            val ex = parsed.exceptionOrNull()
                            if (ex is IllegalStateException && ex.message == "MODERATION_BLOCKED") {
                                return AppResult.Error(
                                    code = AppConstants.ErrorCode.VALIDATION,
                                    message = "Nội dung có từ ngữ không phù hợp với môi trường học tập. Hãy viết lại câu hỏi về bài học."
                                )
                            }
                            val errMsg = "OpenAI trả dữ liệu sai cấu trúc: ${ex?.message}"
                            onFailedAttempt?.invoke(openAiProvider.providerName, fallbackModel, errMsg)
                            lastError = AppResult.Error(AppConstants.ErrorCode.AI_UNAVAILABLE, errMsg)
                        }
                    }
                    is AppResult.Error -> {
                        onFailedAttempt?.invoke(openAiProvider.providerName, fallbackModel, openAiRes.message)
                        lastError = openAiRes
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                val errMsg = "Ngoại lệ khi gọi OpenAI dự phòng: ${e.message}"
                onFailedAttempt?.invoke(openAiProvider.providerName, fallbackModel, errMsg)
                lastError = AppResult.Error(AppConstants.ErrorCode.AI_UNAVAILABLE, errMsg)
            }
        }

        return lastError ?: AppResult.Error(
            code = AppConstants.ErrorCode.AI_UNAVAILABLE,
            message = "Cả Gemini và OpenAI dự phòng đều đang tạm thời gián đoạn, vui lòng thử lại sau."
        )
    }

    companion object {
        private const val TAG = "AiGateway"

        /** Model Gemini nhẹ dùng khi model chính hết hạn mức (đã đo 16/11/2026: 3.5-flash-lite ~1,6s, 3.1-flash-lite ~3,4s). */
        val GEMINI_FALLBACK_MODELS = listOf("gemini-3.5-flash-lite", "gemini-3.1-flash-lite")
    }
}
