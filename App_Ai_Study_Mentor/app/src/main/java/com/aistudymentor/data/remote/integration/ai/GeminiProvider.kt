package com.aistudymentor.data.remote.integration.ai

import android.util.Base64
import android.util.Log
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * [API Chính — Primary] Gọi trực tiếp API chính thức của Google Gemini (`https://generativelanguage.googleapis.com`)
 * với model mặc định `gemini-3.6-flash` (thinking mức `low` để trả lời nhanh), sử dụng khóa xác thực Google API nạp qua BuildConfig / local.properties.
 *
 * Tuân thủ quy ước mục 4.1 (`06_Cau_Truc_Android_MVVM.md` — quy tắc G1, G2, G3, G6).
 * Header: `X-goog-api-key: $apiKey` và URL query: `?key=$apiKey`.
 * Nếu gặp lỗi (HTTP 429 quota, 500/503 server error, timeout), trả về [AppResult.Error]
 * để [AiGateway] tự động kích hoạt chuyển đổi dự phòng (Fallback) sang [OpenAiProvider] (ChatGPT).
 */
@Singleton
class GeminiProvider @Inject constructor(
    @Named("ai") private val httpClient: OkHttpClient,
    private val json: Json,
    private val health: AiProviderHealth
) : IAiProvider {

    override val providerName: String = "gemini"

    override suspend fun generate(
        request: AiRequestDto,
        apiKey: String,
        model: String,
        onDelta: (suspend (String) -> Unit)?
    ): AppResult<AiResultDto> = withContext(Dispatchers.IO) {
        val targetApiKey = apiKey.trim().ifBlank { DEFAULT_GOOGLE_GEMINI_KEY }
        val targetModel = model.trim().let { m ->
            when {
                m.isBlank() || m.contains("vgpt") || m.contains("chib") || m.contains("gpt") -> DEFAULT_GOOGLE_GEMINI_MODEL
                m.startsWith("models/") -> m.removePrefix("models/")
                else -> m
            }
        }

        try {
            // Khóa chỉ gửi qua header `X-goog-api-key` (không để trên URL ⇒ không lộ trong log)
            // Có onDelta ⇒ nhận chữ theo luồng (SSE) để hiện ngay; không ⇒ chờ trọn câu như cũ.
            val urlString = if (onDelta != null) {
                "$GOOGLE_GEMINI_BASE_URL/models/$targetModel:streamGenerateContent?alt=sse"
            } else {
                "$GOOGLE_GEMINI_BASE_URL/models/$targetModel:generateContent"
            }
            val url = URL(urlString)
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                // Chờ ngắn để Gemini treo thì sớm chuyển sang OpenAI dự phòng (tổng thời gian: AiRepositoryImpl)
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("X-goog-api-key", targetApiKey)
            }

            val jsonBody = JSONObject().apply {
                if (request.systemPrompt.isNotBlank()) {
                    val systemInstruction = JSONObject().apply {
                        val parts = JSONArray().apply {
                            put(JSONObject().apply { put("text", request.systemPrompt) })
                        }
                        put("parts", parts)
                    }
                    put("systemInstruction", systemInstruction)
                }

                val contentsArray = JSONArray().apply {
                    val userContent = JSONObject().apply {
                        put("role", "user")
                        val parts = JSONArray().apply {
                            if (request.attachmentBytes != null && !request.attachmentMimeType.isNullOrBlank()) {
                                val inlineData = JSONObject().apply {
                                    put("mime_type", request.attachmentMimeType)
                                    put("data", Base64.encodeToString(request.attachmentBytes, Base64.NO_WRAP))
                                }
                                put(JSONObject().apply { put("inline_data", inlineData) })
                            }
                            put(JSONObject().apply { put("text", request.userPrompt) })
                        }
                        put("parts", parts)
                    }
                    put(userContent)
                }
                put("contents", contentsArray)

                val generationConfig = JSONObject().apply {
                    put("temperature", 0.2)
                    request.maxOutputTokens?.let { put("maxOutputTokens", it) }
                    if (request.expectJson) {
                        put("responseMimeType", "application/json")
                    }
                    // Gemini 3.x mặc định "nghĩ" lâu (mức medium/high). Mức `low` giữ chất lượng mà nhanh hơn nhiều.
                    // Gemini 2.x không có field này ⇒ không gửi (tránh lỗi 400).
                    if (targetModel.startsWith("gemini-3")) {
                        put("thinkingConfig", JSONObject().apply { put("thinkingLevel", THINKING_LEVEL) })
                    }
                }
                put("generationConfig", generationConfig)
            }

            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(jsonBody.toString())
                writer.flush()
            }

            val responseCode = connection.responseCode
            if (onDelta != null && responseCode == HttpURLConnection.HTTP_OK) {
                return@withContext readSse(connection, targetModel, onDelta)
            }
            val responseText = if (responseCode == HttpURLConnection.HTTP_OK) {
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: "Lỗi HTTP $responseCode"
            }

            if (responseCode == HttpURLConnection.HTTP_OK) {
                val rootJson = JSONObject(responseText)
                val candidates = rootJson.optJSONArray("candidates")
                val candidate = candidates?.optJSONObject(0)
                val contentObj = candidate?.optJSONObject("content")
                val partsArray = contentObj?.optJSONArray("parts")

                // Ghép mọi phần văn bản (model có thinking có thể trả nhiều part); bỏ phần "thought"
                val generatedText = buildString {
                    for (i in 0 until (partsArray?.length() ?: 0)) {
                        val part = partsArray?.optJSONObject(i) ?: continue
                        if (part.optBoolean("thought", false)) continue
                        append(part.optString("text"))
                    }
                }
                if (generatedText.isBlank()) {
                    return@withContext AppResult.Error(
                        AppConstants.ErrorCode.AI_UNAVAILABLE,
                        "Google Gemini ($targetModel) trả về nội dung rỗng",
                        httpStatus = responseCode
                    )
                }

                val usage = rootJson.optJSONObject("usageMetadata")
                val inputTokens = usage?.optInt("promptTokenCount", 0) ?: 0
                val outputTokens = usage?.optInt("candidatesTokenCount", 0) ?: 0

                AppResult.Success(
                    AiResultDto(
                        rawText = cleanJsonFence(generatedText),
                        provider = providerName,
                        model = targetModel,
                        inputTokens = inputTokens,
                        outputTokens = outputTokens
                    )
                )
            } else {
                val errorCode = when (responseCode) {
                    429 -> AppConstants.ErrorCode.QUOTA_EXCEEDED
                    in 500..599 -> AppConstants.ErrorCode.AI_UNAVAILABLE
                    else -> AppConstants.ErrorCode.AI_UNAVAILABLE
                }
                // Ngắt mạch: 429 (hết hạn mức) / 503 (quá tải) ⇒ khóa model này một lúc để các câu sau bỏ qua ngay.
                when (responseCode) {
                    429 -> health.blockFor(
                        AiProviderHealth.keyFor(providerName, targetModel),
                        AiProviderHealth.parseRetryDelayMillis(responseText) ?: if (responseText.contains("PerDay")) 3_600_000L else 60_000L
                    )
                    503 -> health.blockFor(AiProviderHealth.keyFor(providerName, targetModel), 45_000L)
                }
                Log.w(TAG, "Google Gemini API lỗi HTTP $responseCode ($targetModel): ${responseText.take(300)} -> chuyển bậc kế")
                AppResult.Error(
                    code = errorCode,
                    message = "Google Gemini trả mã lỗi $responseCode: $responseText",
                    httpStatus = responseCode
                )
            }
        } catch (e: SocketTimeoutException) {
            Log.w(TAG, "Google Gemini timeout ($targetModel): ${e.message} -> Kích hoạt Fallback sang OpenAI")
            AppResult.Error(
                code = AppConstants.ErrorCode.NETWORK,
                message = "Google Gemini timeout: ${e.message}"
            )
        } catch (e: Exception) {
            Log.w(TAG, "Google Gemini ngoại lệ ($targetModel): ${e.message} -> Kích hoạt Fallback sang OpenAI")
            AppResult.Error(
                code = AppConstants.ErrorCode.AI_UNAVAILABLE,
                message = "Lỗi kết nối Google Gemini: ${e.message}"
            )
        }
    }

    /**
     * Đọc luồng SSE của `streamGenerateContent`: mỗi dòng `data: {json}` chứa một đoạn chữ mới ⇒ gọi [onDelta] ngay.
     * Bỏ phần "thought". Trả toàn văn + số token ở cuối để ghi `ai_usage_logs` như bản không-stream.
     */
    private suspend fun readSse(
        connection: HttpURLConnection,
        targetModel: String,
        onDelta: suspend (String) -> Unit
    ): AppResult<AiResultDto> {
        val full = StringBuilder()
        var inputTokens = 0
        var outputTokens = 0
        connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                if (!line.startsWith("data:")) continue
                val payload = line.removePrefix("data:").trim()
                if (payload.isEmpty() || payload == "[DONE]") continue
                val chunk = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                val parts = chunk.optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")
                for (i in 0 until (parts?.length() ?: 0)) {
                    val part = parts?.optJSONObject(i) ?: continue
                    if (part.optBoolean("thought", false)) continue
                    val text = part.optString("text")
                    if (text.isNotEmpty()) {
                        full.append(text)
                        onDelta(text)
                    }
                }
                chunk.optJSONObject("usageMetadata")?.let { usage ->
                    inputTokens = usage.optInt("promptTokenCount", inputTokens)
                    outputTokens = usage.optInt("candidatesTokenCount", outputTokens)
                }
            }
        }
        if (full.isBlank()) {
            return AppResult.Error(
                AppConstants.ErrorCode.AI_UNAVAILABLE,
                "Google Gemini ($targetModel) trả về nội dung rỗng",
                httpStatus = HttpURLConnection.HTTP_OK
            )
        }
        return AppResult.Success(
            AiResultDto(
                rawText = cleanJsonFence(full.toString()),
                provider = providerName,
                model = targetModel,
                inputTokens = inputTokens,
                outputTokens = outputTokens
            )
        )
    }

    private fun cleanJsonFence(raw: String): String =
        raw.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

    companion object {
        private const val TAG = "GeminiProvider"
        const val GOOGLE_GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        /** Xem lý do chọn model ở [AiPrompts.DEFAULT_GEMINI_MODEL]. */
        const val DEFAULT_GOOGLE_GEMINI_MODEL = AiPrompts.DEFAULT_GEMINI_MODEL
        /** Mức suy nghĩ của Gemini 3.x: `low` — đo thực tế 1–5s/câu, đủ chính xác cho bài tập phổ thông. */
        const val THINKING_LEVEL = "low"
        const val CONNECT_TIMEOUT_MS = 5_000
        /** Chờ tối đa 18s (câu 10 ý / ảnh đo được 4–9s); quá ⇒ chuyển OpenAI dự phòng. */
        const val READ_TIMEOUT_MS = 18_000
        val DEFAULT_GOOGLE_GEMINI_KEY: String get() = com.aistudymentor.BuildConfig.GEMINI_API_KEY
    }
}
