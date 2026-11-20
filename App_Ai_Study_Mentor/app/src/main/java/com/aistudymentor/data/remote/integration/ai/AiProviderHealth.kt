package com.aistudymentor.data.remote.integration.ai

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Ngắt mạch cho từng model AI: khi DeepSeek trả 429 (hết hạn mức) hay 503 (quá tải), [AiGateway] nhớ "model này bị khóa
 * đến giờ X" để các câu hỏi sau BỎ QUA ngay, đi thẳng sang ChatGPT dự phòng thay vì mất 1 vòng mạng thất bại.
 * Lưu bằng SharedPreferences nên còn nguyên sau khi tắt/mở app; hết mốc thì tự thử lại.
 */
@Singleton
class AiProviderHealth @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs: SharedPreferences = context.getSharedPreferences("ai_provider_health", Context.MODE_PRIVATE)

    fun isBlocked(modelKey: String, now: Long = System.currentTimeMillis()): Boolean =
        prefs.getLong(modelKey, 0L) > now

    fun blockedUntil(modelKey: String): Long = prefs.getLong(modelKey, 0L)

    fun blockFor(modelKey: String, millis: Long, now: Long = System.currentTimeMillis()) {
        prefs.edit().putLong(modelKey, now + millis.coerceIn(MIN_BLOCK_MS, MAX_BLOCK_MS)).apply()
    }

    fun clear(modelKey: String) {
        if (prefs.contains(modelKey)) prefs.edit().remove(modelKey).apply()
    }

    companion object {
        private const val MIN_BLOCK_MS = 20_000L
        /** Khóa tối đa 6 giờ: hạn mức đặt lại theo ngày nhưng vẫn dò lại định kỳ để không bỏ lỡ lúc mở lại sớm. */
        private const val MAX_BLOCK_MS = 6 * 60 * 60 * 1000L

        /** Khóa theo model của provider: `deepseek:<model>`. */
        fun keyFor(provider: String, model: String) = "$provider:$model"
    }
}
