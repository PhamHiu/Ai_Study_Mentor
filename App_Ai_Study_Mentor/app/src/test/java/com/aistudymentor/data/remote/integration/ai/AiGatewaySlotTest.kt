package com.aistudymentor.data.remote.integration.ai

import android.util.Log
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * A1b-M3 — `AiGateway` gọi theo VỊ TRÍ AI (`primary` ⇒ lỗi ⇒ `fallback`) bằng đúng khóa / model / baseUrl của vị trí,
 * và `provider` ghi vào `ai_usage_logs` (thành công lẫn thất bại) = `ai.<vị trí>_provider` ⇒ server nối được `ai_models`.
 * Kèm hàm chọn cấu hình chat [AiSlotConfig.primaryChat] / [AiSlotConfig.fallbackChat].
 */
class AiGatewaySlotTest {
    private val deepSeek = mockk<DeepSeekProvider>()
    private val openAi = mockk<OpenAiProvider>()
    private val health = mockk<AiProviderHealth>(relaxed = true)
    private val gateway = AiGateway(deepSeek, openAi, health)
    private val request = AiRequestDto(systemPrompt = "", userPrompt = "1 + 1")
    private val primary = AiSlotConfig("deepseek", "https://p.test/v1", "deepseek-v5", "p-key")
    private val fallback = AiSlotConfig("vilao", "https://f.test/v1", "vgpt/gpt-6.1-sol", "f-key")
    private val failed = mutableListOf<Pair<String, String>>()

    private fun ok(provider: String, model: String) =
        AppResult.Success(AiResultDto(rawText = "2", provider = provider, model = model, inputTokens = 5, outputTokens = 1))

    @Before fun setUp() {
        mockkStatic(Log::class)
        every { Log.i(any(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        every { health.isBlocked(any(), any()) } returns false
    }

    @After fun tearDown() { unmockkStatic(Log::class) }

    private suspend fun run() = gateway.executeWithFallback(request, primary, fallback,
        onFailedAttempt = { p, m, _ -> failed += p to m }, parser = { it })

    @Test fun chinhThanhCong_GoiDungViTriChinh_ProviderLaCuaViTri() = runTest {
        coEvery { deepSeek.generate(any(), any(), any(), any(), any()) } returns ok("deepseek-class", "deepseek-v5")

        val res = run()

        coVerify { deepSeek.generate(request, "p-key", "deepseek-v5", null, "https://p.test/v1") }
        assertEquals("deepseek", (res as AppResult.Success).data.rawResult.provider)
    }

    @Test fun chinhLoi_ChuyenDuPhong_LogVaKetQuaDungProviderViTri() = runTest {
        coEvery { deepSeek.generate(any(), any(), any(), any(), any()) } returns
            AppResult.Error(AppConstants.ErrorCode.AI_UNAVAILABLE, "HTTP 500", 500)
        coEvery { openAi.generate(any(), any(), any(), any(), any()) } returns ok("openai", "vgpt/gpt-6.1-sol")

        val res = run()

        coVerify { openAi.generate(request, "f-key", "vgpt/gpt-6.1-sol", null, "https://f.test/v1") }
        assertEquals(listOf("deepseek" to "deepseek-v5"), failed)
        assertEquals("vilao", (res as AppResult.Success).data.rawResult.provider)       // trước: "openai" ⇒ cost_usd = 0
    }

    @Test fun duPhongCungLoi_LogProviderDuPhong() = runTest {
        coEvery { deepSeek.generate(any(), any(), any(), any(), any()) } returns AppResult.Error(AppConstants.ErrorCode.AI_UNAVAILABLE, "x", 503)
        coEvery { openAi.generate(any(), any(), any(), any(), any()) } returns AppResult.Error(AppConstants.ErrorCode.AI_UNAVAILABLE, "y", 500)

        val res = run()

        assertTrue(res is AppResult.Error)
        assertEquals(listOf("deepseek" to "deepseek-v5", "vilao" to "vgpt/gpt-6.1-sol"), failed)
    }

    @Test fun chinh429_KhoaTheoProviderViTri() = runTest {
        coEvery { deepSeek.generate(any(), any(), any(), any(), any()) } returns AppResult.Error(AppConstants.ErrorCode.AI_UNAVAILABLE, "quota", 429)
        coEvery { openAi.generate(any(), any(), any(), any(), any()) } returns ok("openai", "vgpt/gpt-6.1-sol")

        run()

        verify { health.blockFor("deepseek:deepseek-v5", 10 * 60 * 1000L, any()) }
    }

    @Test fun chinhChuaCoKhoa_BoQua_GoiThangDuPhong() = runTest {
        coEvery { openAi.generate(any(), any(), any(), any(), any()) } returns ok("openai", "vgpt/gpt-6.1-sol")

        val res = gateway.executeWithFallback(request, primary.copy(apiKey = ""), fallback, parser = { it })

        coVerify(exactly = 0) { deepSeek.generate(any(), any(), any(), any(), any()) }
        assertTrue(res is AppResult.Success)
    }

    // ── Chọn cấu hình chat ──

    @Test fun primaryChat_KhoaServer_ThangKhoaDebug_KeCaCoTep() = runTest {
        val server = mapOf("ai.primary_api_key" to "server-key")

        val slot = AiSlotConfig.primaryChat({ server[it] }, vision = true, debugMainKey = "main", debugContentKey = "content")

        assertEquals("server-key", slot.apiKey)
    }

    @Test fun primaryChat_ChuaCoKhoaServer_CoTep_DungKhoaContentDebug() = runTest {
        assertEquals("content", AiSlotConfig.primaryChat({ null }, vision = true, debugMainKey = "main", debugContentKey = "content").apiKey)
        assertEquals("main", AiSlotConfig.primaryChat({ null }, vision = false, debugMainKey = "main", debugContentKey = "content").apiKey)
        assertEquals("main", AiSlotConfig.primaryChat({ null }, vision = true, debugMainKey = "main", debugContentKey = "").apiKey)
    }

    @Test fun primaryChat_MacDinh_VaBoModelGeminiCu() = runTest {
        assertEquals(AiSlotConfig("deepseek", AiSlotConfig.DEFAULT_BASE_URL, DeepSeekProvider.DEFAULT_MAIN_MODEL, ""),
            AiSlotConfig.primaryChat({ null }, vision = false, debugMainKey = "", debugContentKey = ""))
        val legacy = mapOf("ai.primary_model" to "gemini-2.5-flash")
        assertEquals(DeepSeekProvider.DEFAULT_MAIN_MODEL,
            AiSlotConfig.primaryChat({ legacy[it] }, vision = false, debugMainKey = "", debugContentKey = "").model)
    }

    @Test fun fallbackChat_MacDinhLaVilao() = runTest {
        assertEquals(AiSlotConfig("vilao", AiSlotConfig.DEFAULT_BASE_URL, OpenAiProvider.DEFAULT_OPENAI_VILAO_MODEL, "dbg"),
            AiSlotConfig.fallbackChat({ null }, debugKey = "dbg"))
    }
}
