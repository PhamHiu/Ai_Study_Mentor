package com.aistudymentor.data.remote.integration.ai

import com.aistudymentor.data.remote.dto.ai.AiChatRequestDto
import com.aistudymentor.utils.AppConstants.ErrorCode
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** AA-M1 — `ServerAiClient`: gọi `POST /api/v1/ai/chat` (SSE) + `/ai/image` của server. Interceptor giả thay server. */
class ServerAiClientTest {

    private var request: Request? = null
    private var body: String? = null

    private fun client(status: Int = 200, contentType: String = "text/event-stream", response: String = "", fail: IOException? = null) =
        ServerAiClient(OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            request = chain.request()
            body = chain.request().body?.let { b -> Buffer().also { b.writeTo(it) }.readUtf8() }
            fail?.let { throw it }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status).message("x")
                .body(response.toResponseBody(contentType.toMediaType())).build()
        }).build(), AppJson, "http://server.test/")

    private val usage = """{"feature":"chat","provider":"deepseek","model":"m","status":"success","createdAt":"2026-11-29T00:00:00Z","inputTokens":3,"outputTokens":4}"""
    private val done = """event: done
data: {"text":"Xin chào","usageUid":"u-1","usage":$usage}

"""

    private fun sse(vararg events: Pair<String, String>) = events.joinToString("") { (n, d) -> "event: $n\ndata: $d\n\n" }

    @Test
    fun guiDungUrlVaBody() = runBlocking {
        client(response = done).chat(AiChatRequestDto(feature = "chat", systemPrompt = "S", userPrompt = "U", maxOutputTokens = 1500), {}, {})

        assertEquals("http://server.test/api/v1/ai/chat", request!!.url.toString())
        assertEquals("POST", request!!.method)
        assertEquals("text/event-stream", request!!.header("Accept"))
        val json = Json.parseToJsonElement(body!!).jsonObject
        assertEquals("chat", json["feature"]!!.jsonPrimitive.content)
        assertEquals("U", json["userPrompt"]!!.jsonPrimitive.content)
        assertEquals("1500", json["maxOutputTokens"]!!.jsonPrimitive.content)
        assertFalse("không gửi field mặc định", json.containsKey("preferFallback"))
    }

    @Test
    fun docDeltaRestartDone() = runBlocking {
        val events = mutableListOf<String>()
        val res = client(response = ": ping\n\n" + sse("delta" to """{"text":"Xin "}""", "restart" to "{}", "delta" to """{"text":"chào"}""") + done)
            .chat(AiChatRequestDto(feature = "chat", userPrompt = "U"), { events += "d:$it" }, { events += "restart" })

        assertEquals(listOf("d:Xin ", "restart", "d:chào"), events)
        val data = (res as AppResult.Success).data
        assertEquals("Xin chào", data.text)
        assertEquals("u-1", data.usageUid)
        assertEquals(3 to 4, data.usage.inputTokens to data.usage.outputTokens)
    }

    @Test
    fun suKienError_TraDungMa() = runBlocking {
        val res = client(response = sse("error" to """{"success":false,"message":"hết tiền","errorCode":"PAYMENT_REQUIRED"}"""))
            .chat(AiChatRequestDto(feature = "chat", userPrompt = "U"), {}, {})

        assertEquals(ErrorCode.PAYMENT_REQUIRED, (res as AppResult.Error).code)
        assertEquals("hết tiền", res.message)
    }

    @Test
    fun http429Quota_JsonApiResponse() = runBlocking {
        val res = client(429, "application/json", """{"success":false,"message":"Đã dùng hết 30/30 lượt hôm nay.","errorCode":"QUOTA_EXCEEDED"}""")
            .chat(AiChatRequestDto(feature = "chat", userPrompt = "U"), {}, {})

        res as AppResult.Error
        assertEquals(ErrorCode.QUOTA_EXCEEDED, res.code)
        assertEquals(429, res.httpStatus)
        assertTrue(res.message.contains("30/30"))
    }

    @Test
    fun http429RateLimit_KhongBody_LaAiUnavailable() = runBlocking {
        val res = client(429, "text/plain", "").chat(AiChatRequestDto(feature = "chat", userPrompt = "U"), {}, {})

        assertEquals(ErrorCode.AI_UNAVAILABLE, (res as AppResult.Error).code)
    }

    @Test
    fun http401_Unauthorized() = runBlocking {
        val res = client(401, "text/plain", "").chat(AiChatRequestDto(feature = "chat", userPrompt = "U"), {}, {})

        assertEquals(ErrorCode.UNAUTHORIZED, (res as AppResult.Error).code)
    }

    @Test
    fun streamDutKhongCoDone_LaNetwork() = runBlocking {
        val res = client(response = sse("delta" to """{"text":"dở"}""")).chat(AiChatRequestDto(feature = "chat", userPrompt = "U"), {}, {})

        assertEquals(ErrorCode.NETWORK, (res as AppResult.Error).code)
    }

    @Test
    fun matMang_LaNetwork() = runBlocking {
        val res = client(fail = IOException("mất mạng")).chat(AiChatRequestDto(feature = "chat", userPrompt = "U"), {}, {})

        assertEquals(ErrorCode.NETWORK, (res as AppResult.Error).code)
    }

    @Test
    fun matMang_KhongLoChiTietKyThuat() = runBlocking {
        val res = client(fail = IOException("Failed to connect to /10.0.2.2:5235")).chat(AiChatRequestDto(feature = "chat", userPrompt = "U"), {}, {})

        assertEquals(ServerAiClient.NETWORK_MESSAGE, (res as AppResult.Error).message)
    }

    @Test
    fun duLieuHong_KhongHienJsonTho() = runBlocking {
        val res = client(response = sse("done" to """{"text": 1, broken""")).chat(AiChatRequestDto(feature = "chat", userPrompt = "U"), {}, {})

        val msg = (res as AppResult.Error).message
        assertEquals(ServerAiClient.UNREADABLE_MESSAGE, msg)
        assertFalse(msg.contains("{"))
    }

    @Test
    fun anh_TraUrlVaUsage() = runBlocking {
        val res = client(200, "application/json", """{"success":true,"data":{"url":"https://img/a.png","usageUid":"u-2","usage":$usage}}""")
            .image("con mèo")

        assertEquals("http://server.test/api/v1/ai/image", request!!.url.toString())
        assertEquals("con mèo", Json.parseToJsonElement(body!!).jsonObject["prompt"]!!.jsonPrimitive.content)
        assertEquals("https://img/a.png", (res as AppResult.Success).data.url)
    }

    @Test
    fun anh_Loi503_TraMaServer() = runBlocking {
        val res = client(503, "application/json", """{"success":false,"message":"Tạo ảnh lỗi","errorCode":"AI_UNAVAILABLE"}""").image("x")

        assertEquals(ErrorCode.AI_UNAVAILABLE, (res as AppResult.Error).code)
    }
}
