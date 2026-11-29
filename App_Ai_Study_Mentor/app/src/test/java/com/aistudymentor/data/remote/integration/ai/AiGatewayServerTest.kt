package com.aistudymentor.data.remote.integration.ai

import com.aistudymentor.data.remote.dto.ai.AiChatDoneDto
import com.aistudymentor.data.remote.dto.ai.AiChatRequestDto
import com.aistudymentor.data.remote.dto.record.AiUsageLogDto
import com.aistudymentor.utils.AppConstants.ErrorCode
import com.aistudymentor.utils.AppResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** AA-M2 — `AiGateway` gọi AI QUA SERVER: chuẩn bị tệp, parser lỗi ⇒ hỏi lại vị trí dự phòng (cùng nhóm log), kiểm duyệt. */
class AiGatewayServerTest {
    private val server = mockk<ServerAiClient>()
    private val pdf = mockk<PdfRasterizer>()
    private val gateway = AiGateway(server, pdf)

    private fun done(text: String, uid: String = "u-1") =
        AppResult.Success(AiChatDoneDto(text, uid, AiUsageLogDto("chat", "deepseek", "m", 1, 2, "success", null, "2026-11-29T00:00:00Z")))

    private val sent = mutableListOf<AiChatRequestDto>()

    private fun serverReturns(vararg results: AppResult<AiChatDoneDto>) {
        val queue = ArrayDeque(results.toList())
        val req = slot<AiChatRequestDto>()
        coEvery { server.chat(capture(req), any(), any()) } answers { sent += req.captured; queue.removeFirst() }
    }

    @Test
    fun parserOk_TraKetQua_GuiDungRequest() = runBlocking {
        serverReturns(done("42"))

        val res = gateway.execute("chat", AiRequestDto("S", "U", maxOutputTokens = 1500, expectJson = false)) { it.toInt() }

        val outcome = (res as AppResult.Success).data
        assertEquals(42, outcome.data)
        assertEquals("u-1", outcome.done.usageUid)
        val r = sent.single()
        assertEquals(listOf("chat", "S", "U"), listOf(r.feature, r.systemPrompt, r.userPrompt))
        assertEquals(1500, r.maxOutputTokens)
        assertEquals(false, r.preferFallback)
        assertNull(r.attachmentBase64)
    }

    @Test
    fun parserLoi_HoiLaiDuPhong_CungNhomLog() = runBlocking {
        serverReturns(done("không phải số", "u-1"), done("7", "u-1"))
        var restarts = 0

        val res = gateway.execute("game", AiRequestDto("S", "U"), onRestart = { restarts++ }) { it.toInt() }

        assertEquals(7, (res as AppResult.Success).data.data)
        assertEquals(listOf(false, true), sent.map { it.preferFallback })
        assertEquals("lần hỏi lại gộp vào log lần đầu ⇒ không mất thêm lượt", "u-1", sent[1].groupUid)
        assertEquals(1, restarts)
    }

    @Test
    fun parserLoiCa2Lan_AiUnavailable() = runBlocking {
        serverReturns(done("x"), done("y"))

        val res = gateway.execute("game", AiRequestDto("S", "U")) { it.toInt() }

        assertEquals(ErrorCode.AI_UNAVAILABLE, (res as AppResult.Error).code)
    }

    @Test
    fun nhomCoSan_GiuNhomKhiHoiLai() = runBlocking {
        serverReturns(done("x", "g-1"), done("5", "g-1"))

        gateway.execute("game", AiRequestDto("S", "U"), groupUid = "g-1") { it.toInt() }

        assertEquals(listOf("g-1", "g-1"), sent.map { it.groupUid })
    }

    @Test
    fun kiemDuyet_Validation_KhongHoiLai() = runBlocking {
        serverReturns(done("[[MODERATION_BLOCKED]]"))

        val res = gateway.execute("chat", AiRequestDto("S", "U")) { throw IllegalStateException("MODERATION_BLOCKED") }

        assertEquals(ErrorCode.VALIDATION, (res as AppResult.Error).code)
        assertEquals(1, sent.size)
    }

    @Test
    fun loiServer_TraNguyen_KhongHoiLai() = runBlocking {
        serverReturns(AppResult.Error(ErrorCode.QUOTA_EXCEEDED, "hết lượt", 429))

        val res = gateway.execute("chat", AiRequestDto("S", "U")) { it }

        assertEquals(ErrorCode.QUOTA_EXCEEDED, (res as AppResult.Error).code)
        coVerify(exactly = 1) { server.chat(any(), any(), any()) }
    }

    @Test
    fun anh_GuiBase64() = runBlocking {
        serverReturns(done("ok"))

        gateway.execute("chat", AiRequestDto("S", "U", attachmentBytes = byteArrayOf(1, 2, 3), attachmentMimeType = "image/jpeg")) { it }

        assertEquals("image/jpeg", sent.single().attachmentMimeType)
        assertEquals(Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3)), sent.single().attachmentBase64)
    }

    @Test
    fun pdf_DoiSangAnhTrang1() = runBlocking {
        serverReturns(done("ok"))
        every { pdf.firstPageJpeg(any(), any()) } returns byteArrayOf(9)

        gateway.execute("chat", AiRequestDto("S", "U", attachmentBytes = byteArrayOf(1), attachmentMimeType = "application/pdf")) { it }

        val r = sent.single()
        assertEquals("image/jpeg", r.attachmentMimeType)
        assertEquals(Base64.getEncoder().encodeToString(byteArrayOf(9)), r.attachmentBase64)
        assertTrue(r.userPrompt.startsWith("(Ảnh đính kèm là TRANG 1 của tệp PDF.)"))
    }

    @Test
    fun pdfKhongDungDuoc_GuiKhongKemTep() = runBlocking {
        serverReturns(done("ok"))
        every { pdf.firstPageJpeg(any(), any()) } returns null

        gateway.execute("chat", AiRequestDto("S", "U", attachmentBytes = byteArrayOf(1), attachmentMimeType = "application/pdf")) { it }

        assertNull(sent.single().attachmentMimeType)
        assertNull(sent.single().attachmentBase64)
    }
}
