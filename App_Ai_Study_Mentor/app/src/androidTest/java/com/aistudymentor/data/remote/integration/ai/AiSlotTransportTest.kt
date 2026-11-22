package com.aistudymentor.data.remote.integration.ai

import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import kotlin.concurrent.thread

/**
 * A1b-M2 — provider gọi đúng `baseUrl` / `model` / `apiKey` của VỊ TRÍ AI (cấu hình server), không còn URL ghi cứng.
 * Server HTTP giả 1 lượt ở `localhost` (bản debug cho phép http tới localhost — network_security_config).
 */
class AiSlotTransportTest {
    private val server = ServerSocket(0)
    private val baseUrl = "http://localhost:${server.localPort}/proxy/v1"
    @Volatile private var requestLine = ""
    @Volatile private var headers = mapOf<String, String>()
    @Volatile private var body = ""

    @After fun tearDown() { server.close() }

    /** Nhận đúng 1 request, ghi lại dòng đầu / header / body, trả [reply] (HTTP 200, JSON). */
    private fun serveOnce(reply: String) = thread {
        server.accept().use { socket ->
            val input = socket.getInputStream()
            // Đọc theo BYTE: Content-Length tính byte (chữ có dấu > 1 byte)
            fun readLine(): String {
                val out = java.io.ByteArrayOutputStream()
                while (true) {
                    val b = input.read()
                    if (b < 0 || b == '\n'.code) break
                    if (b != '\r'.code) out.write(b)
                }
                return out.toString("UTF-8")
            }
            requestLine = readLine()
            val h = mutableMapOf<String, String>()
            while (true) {
                val line = readLine()
                if (line.isEmpty()) break
                h[line.substringBefore(':').trim().lowercase()] = line.substringAfter(':').trim()
            }
            headers = h
            val buf = ByteArray(h["content-length"]?.toInt() ?: 0)
            var n = 0
            while (n < buf.size) { val r = input.read(buf, n, buf.size - n); if (r < 0) break; n += r }
            body = String(buf, 0, n, Charsets.UTF_8)
            val bytes = reply.toByteArray(Charsets.UTF_8)
            socket.getOutputStream().apply {
                write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                write(bytes)
                flush()
            }
        }
    }

    @Test fun openAiProvider_GoiChatCompletionsCuaViTri() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val provider = OpenAiProvider(OkHttpClient(), AppJson, PdfRasterizer(context))
        val stub = serveOnce("""{"choices":[{"message":{"content":"x = 2"}}],"usage":{"prompt_tokens":7,"completion_tokens":3}}""")

        val res = provider.generate(AiRequestDto(systemPrompt = "", userPrompt = "1 + 1"), apiKey = "slot-key",
            model = "slot-model", onDelta = null, baseUrl = baseUrl)
        stub.join(5_000)

        assertEquals("POST /proxy/v1/chat/completions HTTP/1.1", requestLine)
        assertEquals("Bearer slot-key", headers["authorization"])
        assertEquals("slot-model", JSONObject(body).getString("model"))
        assertTrue(res.toString(), res is AppResult.Success && res.data.rawText == "x = 2")
    }

    @Test fun imageGenClient_GoiImagesCuaViTri_DungModelViTri() = runBlocking {
        val stub = serveOnce("""{"data":[{"url":"https://img.test/a.png"}]}""")

        val res = ImageGenClient().generate("con mèo", AiSlotConfig("vilao", baseUrl, "img-model", "img-key"))
        stub.join(5_000)

        assertEquals("POST /proxy/v1/images/generations HTTP/1.1", requestLine)
        assertEquals("Bearer img-key", headers["authorization"])
        assertEquals("img-model", JSONObject(body).getString("model"))
        assertEquals(AppResult.Success("https://img.test/a.png"), res)
    }
}
