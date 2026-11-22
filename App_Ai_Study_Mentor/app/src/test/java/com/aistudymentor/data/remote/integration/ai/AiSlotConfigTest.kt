package com.aistudymentor.data.remote.integration.ai

import com.aistudymentor.utils.AppConstants.ConfigKey
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A1b-M1 — cấu hình 1 vị trí AI (GHI NHỚ #9): `ai.<primary|fallback|image>_<provider|base_url|model|api_key>` từ
 * `GET /config` (server ghép từ `ai_models`); field nào trống ⇒ dùng mặc định của vị trí đó (debug: `BuildConfig`).
 */
class AiSlotConfigTest {
    private val default = AiSlotConfig(provider = "deepseek", baseUrl = "https://api.vilao.ai/v1", model = "deepseek-v4.1-flash", apiKey = "debug-key")

    @Test fun khoa12_KhopTenServerTra() {
        val slots = listOf(AiSlotConfig.PRIMARY_KEYS to "primary", AiSlotConfig.FALLBACK_KEYS to "fallback", AiSlotConfig.IMAGE_KEYS to "image")
        for ((keys, slot) in slots) {
            assertEquals(listOf("ai.${slot}_provider", "ai.${slot}_base_url", "ai.${slot}_model", "ai.${slot}_api_key"),
                listOf(keys.provider, keys.baseUrl, keys.model, keys.apiKey))
        }
        assertEquals("ai.primary_api_key", ConfigKey.AI_PRIMARY_API_KEY)
        assertEquals("ai.image_model", ConfigKey.AI_IMAGE_MODEL)
    }

    @Test fun serverCoDu_DungGiaTriServer() = runTest {
        val server = mapOf(
            "ai.fallback_provider" to "vilao", "ai.fallback_base_url" to " https://proxy.test/v1 ",
            "ai.fallback_model" to "vgpt/gpt-6.1-sol", "ai.fallback_api_key" to "server-key")

        val slot = AiSlotConfig.resolve({ server[it] }, AiSlotConfig.FALLBACK_KEYS, default)

        assertEquals(AiSlotConfig("vilao", "https://proxy.test/v1", "vgpt/gpt-6.1-sol", "server-key"), slot)
    }

    @Test fun truongTrongHoacThieu_DungMacDinhTungTruong() = runTest {
        // Admin chưa nhập khóa (server trả "") và chưa có base_url ⇒ chỉ 2 field đó lấy mặc định
        val server = mapOf("ai.primary_provider" to "deepseek", "ai.primary_model" to "deepseek-v5", "ai.primary_api_key" to "  ")

        val slot = AiSlotConfig.resolve({ server[it] }, AiSlotConfig.PRIMARY_KEYS, default)

        assertEquals(AiSlotConfig("deepseek", "https://api.vilao.ai/v1", "deepseek-v5", "debug-key"), slot)
    }

    @Test fun chuaCoCauHinh_LayToanBoMacDinh() = runTest {
        assertEquals(default, AiSlotConfig.resolve({ null }, AiSlotConfig.IMAGE_KEYS, default))
    }

    @Test fun url_GhepDuongDan_KheCoDauGach() {
        assertEquals("https://api.vilao.ai/v1/chat/completions", default.chatCompletionsUrl)
        assertEquals("https://api.vilao.ai/v1/images/generations", default.copy(baseUrl = "https://api.vilao.ai/v1/").imagesUrl)
    }
}
