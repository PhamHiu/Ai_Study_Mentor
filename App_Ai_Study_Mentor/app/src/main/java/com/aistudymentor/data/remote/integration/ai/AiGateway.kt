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
 * **Bước 1: Gọi DeepSeek (API chính) trước ⇒ Bước 2: Kiểm tra kết quả (bắt lỗi 429, 500/503, timeout, sai JSON) ⇒ Bước 3: Tự động chuyển sang OpenAI / ChatGPT (API phụ)**
 * (06, Mục 4.1 — quy tắc G1, G3).
 *
 * Chỉ `AiRepositoryImpl` được phép gọi lớp này.
 */
@Singleton
class AiGateway @Inject constructor(
    private val deepSeekProvider: DeepSeekProvider,
    private val openAiProvider: OpenAiProvider,
    private val health: AiProviderHealth
) {

    /**
     * Thực thi thuật toán Fallback Pattern:
     * 1. Gọi [deepSeekProvider] trước.
     * 2. Nếu thành công và [parser] hợp lệ -> trả về kết quả ngay cho người dùng.
     *    Nếu gặp lỗi (HTTP 429 hết quota, 500/503 lỗi server, timeout, hoặc ngoại lệ) -> bắt lỗi (`try-catch`),
     *    ghi nhận `onFailedAttempt` và chuyển sang bước 3.
     * 3. Tự động chuyển sang gọi [openAiProvider] (ChatGPT dự phòng):
     *    - Nếu thành công -> log cảnh báo đã dùng API dự phòng và trả về kết quả cho người dùng.
     *    - Nếu cả 2 cùng lỗi -> trả về thông báo lỗi tổng thể.
     */
    suspend fun <T> executeWithFallback(
        request: AiRequestDto,
        primaryApiKey: String,
        primaryModel0: String,
        openAiApiKey: String,
        openAiModel: String,
        onFailedAttempt: (suspend (provider: String, model: String, errorMsg: String) -> Unit)? = null,
        onDelta: (suspend (String) -> Unit)? = null,
        onRestart: (suspend () -> Unit)? = null,
        parser: (String) -> T
    ): AppResult<AiParsedOutcome<T>> {
        val primaryKey = primaryApiKey.ifBlank { DeepSeekProvider.MAIN_KEY }
        val configuredModel = primaryModel0.ifBlank { DeepSeekProvider.DEFAULT_MAIN_MODEL }
        // Thang bậc DeepSeek: model cấu hình → các model nhẹ (hạn mức riêng, nhanh) → OpenAI dự phòng.
        val primaryLadder = (listOf(configuredModel) + PRIMARY_EXTRA_MODELS).distinct()
        val fallbackKey = openAiApiKey.ifBlank { OpenAiProvider.DEFAULT_OPENAI_VILAO_KEY }
        val fallbackModel = openAiModel.ifBlank { OpenAiProvider.DEFAULT_OPENAI_VILAO_MODEL }

        var lastError: AppResult.Error? = null

        // ── Bước 1 & 2: Gọi API Chính (DeepSeek) trước và kiểm tra kết quả ──
        if (primaryKey.isNotBlank()) {
          for (primaryModel in primaryLadder) {
            if (health.isBlocked(AiProviderHealth.keyFor(deepSeekProvider.providerName, primaryModel))) {
                Log.i(TAG, "Bỏ qua DeepSeek $primaryModel (đang khóa do hết hạn mức / quá tải)")
                continue
            }
            try {
                when (val primaryRes = deepSeekProvider.generate(request, primaryKey, primaryModel, onDelta, AiSlotConfig.DEFAULT_BASE_URL)) {
                    is AppResult.Success -> {
                        val parsed = runCatching { parser(primaryRes.data.rawText) }
                        if (parsed.isSuccess) {
                            return AppResult.Success(AiParsedOutcome(parsed.getOrThrow(), primaryRes.data))
                        } else {
                            val ex = parsed.exceptionOrNull()
                            if (ex is IllegalStateException && ex.message == "MODERATION_BLOCKED") {
                                return AppResult.Error(
                                    code = AppConstants.ErrorCode.VALIDATION,
                                    message = "Nội dung có từ ngữ không phù hợp với môi trường học tập. Hãy viết lại câu hỏi về bài học."
                                )
                            }
                            val errMsg = "DeepSeek trả dữ liệu sai cấu trúc: ${ex?.message}"
                            Log.w(TAG, "$errMsg -> Chuyển sang API dự phòng OpenAI (ChatGPT)")
                            onFailedAttempt?.invoke(deepSeekProvider.providerName, primaryModel, errMsg)
                            lastError = AppResult.Error(AppConstants.ErrorCode.AI_UNAVAILABLE, errMsg)
                        }
                    }
                    is AppResult.Error -> {
                        Log.w(
                            TAG,
                            "DeepSeek thất bại (code=${primaryRes.code}, http=${primaryRes.httpStatus}): ${primaryRes.message} -> Tự động chuyển sang OpenAI (ChatGPT)"
                        )
                        onFailedAttempt?.invoke(deepSeekProvider.providerName, primaryModel, primaryRes.message)
                        // Hết hạn mức (429) / quá tải (503) ⇒ khóa model một lúc: các câu sau đi thẳng sang ChatGPT,
                        // không mất thêm một vòng gọi thất bại.
                        blockMillisFor(primaryRes.httpStatus)?.let { ms ->
                            health.blockFor(AiProviderHealth.keyFor(deepSeekProvider.providerName, primaryModel), ms)
                        }
                        lastError = primaryRes
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                val errMsg = "Ngoại lệ khi gọi DeepSeek: ${e.message}"
                Log.w(TAG, "$errMsg -> Tự động chuyển sang OpenAI (ChatGPT)")
                onFailedAttempt?.invoke(deepSeekProvider.providerName, primaryModel, errMsg)
                lastError = AppResult.Error(AppConstants.ErrorCode.AI_UNAVAILABLE, errMsg)
            }
            // Lượt này thất bại (lỗi API, sai cấu trúc hoặc đứt mạng giữa chừng) ⇒ xóa chữ dở dang đã stream
            // trước khi thử lượt sau, để câu trả lời mới không nối tiếp vào phần cũ.
            onRestart?.invoke()
          }
        }

        // ── Bước 3: Tự động chuyển sang gọi API Phụ (OpenAI / ChatGPT) ──
        if (fallbackKey.isNotBlank()) {
            try {
                when (val openAiRes = openAiProvider.generate(request, fallbackKey, fallbackModel, onDelta, AiSlotConfig.DEFAULT_BASE_URL)) {
                    is AppResult.Success -> {
                        val parsed = runCatching { parser(openAiRes.data.rawText) }
                        if (parsed.isSuccess) {
                            Log.i(TAG, "Đã sử dụng thành công API dự phòng OpenAI ($fallbackModel) sau khi DeepSeek gặp sự cố.")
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
            message = "Cả DeepSeek và OpenAI dự phòng đều đang tạm thời gián đoạn, vui lòng thử lại sau."
        )
    }

    companion object {
        private const val TAG = "AiGateway"
        private const val QUOTA_BLOCK_MS = 10 * 60 * 1000L
        private const val OVERLOAD_BLOCK_MS = 60 * 1000L

        /** Thời gian khóa model theo mã HTTP lỗi; `null` ⇒ lỗi tạm thời khác, không khóa. */
        internal fun blockMillisFor(httpStatus: Int?): Long? = when (httpStatus) {
            429 -> QUOTA_BLOCK_MS
            503 -> OVERLOAD_BLOCK_MS
            else -> null
        }

        /** Model DeepSeek nhẹ dùng khi model chính hết hạn mức (đã đo 16/11/2026: 3.5-flash-lite ~1,6s, 3.1-flash-lite ~3,4s). */
        val PRIMARY_EXTRA_MODELS = emptyList<String>()
    }
}
