package com.aistudymentor.data.remote.integration.ai

import com.aistudymentor.utils.AppConstants.ConfigKey

/**
 * Cấu hình 1 vị trí AI (`primary` | `fallback` | `image`) — khớp `app_settings` + `ai_models` của server:
 * `GET /config` trả `ai.<vị trí>_provider`, `_base_url`, `_model`, `_api_key`.
 * [provider] ghi vào `ai_usage_logs.provider` ⇒ server nối được `ai_models` để tính `cost_usd`.
 */
data class AiSlotConfig(
    val provider: String,
    /** Gốc API kiểu OpenAI, vd `https://api.vilao.ai/v1` (có hay không dấu `/` cuối đều được). */
    val baseUrl: String,
    val model: String,
    val apiKey: String
) {
    val chatCompletionsUrl: String get() = baseUrl.trimEnd('/') + "/chat/completions"
    val imagesUrl: String get() = baseUrl.trimEnd('/') + "/images/generations"

    /** 4 khóa `app_settings` của 1 vị trí. */
    data class Keys(val provider: String, val baseUrl: String, val model: String, val apiKey: String)

    companion object {
        const val DEFAULT_BASE_URL = "https://api.vilao.ai/v1"

        val PRIMARY_KEYS = Keys(ConfigKey.AI_PRIMARY_PROVIDER, ConfigKey.AI_PRIMARY_BASE_URL, ConfigKey.AI_PRIMARY_MODEL, ConfigKey.AI_PRIMARY_API_KEY)
        val FALLBACK_KEYS = Keys(ConfigKey.AI_FALLBACK_PROVIDER, ConfigKey.AI_FALLBACK_BASE_URL, ConfigKey.AI_FALLBACK_MODEL, ConfigKey.AI_FALLBACK_API_KEY)
        val IMAGE_KEYS = Keys(ConfigKey.AI_IMAGE_PROVIDER, ConfigKey.AI_IMAGE_BASE_URL, ConfigKey.AI_IMAGE_MODEL, ConfigKey.AI_IMAGE_API_KEY)

        /**
         * Vị trí chat chính. Khóa server luôn thắng; chưa có khóa server (bản debug) ⇒ câu có tệp / "AI số 3"
         * ([vision]) dùng [debugContentKey] (hạn mức riêng) nếu có, còn lại [debugMainKey].
         */
        suspend fun primaryChat(read: suspend (String) -> String?, vision: Boolean, debugMainKey: String, debugContentKey: String): AiSlotConfig {
            val debugKey = if (vision && debugContentKey.isNotBlank()) debugContentKey else debugMainKey
            val slot = resolve(read, PRIMARY_KEYS, AiSlotConfig("deepseek", DEFAULT_BASE_URL, DeepSeekProvider.DEFAULT_MAIN_MODEL, debugKey))
            // Cấu hình cũ còn model Gemini (đã bỏ) ⇒ model mặc định
            return if (slot.model.startsWith("gemini")) slot.copy(model = DeepSeekProvider.DEFAULT_MAIN_MODEL) else slot
        }

        /** Vị trí chat dự phòng (mặc định Vilao — khớp `ai_models` seed của server). */
        suspend fun fallbackChat(read: suspend (String) -> String?, debugKey: String): AiSlotConfig =
            resolve(read, FALLBACK_KEYS, AiSlotConfig("vilao", DEFAULT_BASE_URL, OpenAiProvider.DEFAULT_OPENAI_VILAO_MODEL, debugKey))

        /** Đọc từng field qua [read] (cấu hình server); field thiếu / trống ⇒ lấy của [default]. */
        suspend fun resolve(read: suspend (String) -> String?, keys: Keys, default: AiSlotConfig): AiSlotConfig {
            suspend fun value(key: String) = read(key)?.trim()?.takeIf { it.isNotEmpty() }
            return AiSlotConfig(
                provider = value(keys.provider) ?: default.provider,
                baseUrl = value(keys.baseUrl) ?: default.baseUrl,
                model = value(keys.model) ?: default.model,
                apiKey = value(keys.apiKey) ?: default.apiKey
            )
        }
    }
}
