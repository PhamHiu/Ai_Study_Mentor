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
 * [API Phụ — Fallback ChatGPT] Nhà cung cấp dự phòng khi [GeminiProvider] gặp lỗi (HTTP 429, 500/503, timeout, sai JSON).
 * Gọi API Vilao AI với model `vgpt/gpt-6.1-sol` (06, Mục 4.1 — quy tắc G1, G2, G3).
 */
@Singleton
class OpenAiProvider @Inject constructor(
    @Named("ai") private val httpClient: OkHttpClient,
    private val json: Json
) : IAiProvider {

    override val providerName: String = "openai"

    override suspend fun generate(
        request: AiRequestDto,
        apiKey: String,
        model: String
    ): AppResult<AiResultDto> = withContext(Dispatchers.IO) {
        val targetApiKey = apiKey.trim().ifBlank { DEFAULT_OPENAI_VILAO_KEY }
        val targetModel = if (model.isBlank() || model == "gpt-4o-mini") {
            DEFAULT_OPENAI_VILAO_MODEL
        } else {
            model.trim()
        }

        try {
            val url = URL(VILAO_CHAT_COMPLETIONS_URL)
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 8000
                readTimeout = 20000
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Connection", "keep-alive")
                setRequestProperty("Authorization", "Bearer $targetApiKey")
            }

            val jsonBody = JSONObject().apply {
                put("model", targetModel)
                put("temperature", 0.2)
                put("max_tokens", 2048)

                val messagesArray = JSONArray().apply {
                    if (request.systemPrompt.isNotBlank()) {
                        put(
                            JSONObject().apply {
                                put("role", "system")
                                put("content", request.systemPrompt)
                            }
                        )
                    }

                    val userMessageObj = JSONObject().apply {
                        put("role", "user")
                        if (request.attachmentBytes != null && !request.attachmentMimeType.isNullOrBlank() && request.attachmentMimeType.startsWith("image/")) {
                            val base64Data = Base64.encodeToString(request.attachmentBytes, Base64.NO_WRAP)
                            val dataUri = "data:${request.attachmentMimeType};base64,$base64Data"
                            val contentParts = JSONArray().apply {
                                put(JSONObject().apply {
                                    put("type", "text")
                                    put("text", request.userPrompt)
                                })
                                put(JSONObject().apply {
                                    put("type", "image_url")
                                    put("image_url", JSONObject().apply {
                                        put("url", dataUri)
                                    })
                                })
                            }
                            put("content", contentParts)
                        } else {
                            put("content", request.userPrompt)
                        }
                    }
                    put(userMessageObj)
                }
                put("messages", messagesArray)
            }

            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(jsonBody.toString())
                writer.flush()
            }

            val responseCode = connection.responseCode
            val responseText = if (responseCode == HttpURLConnection.HTTP_OK) {
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: "Lỗi $responseCode"
            }

            if (responseCode == HttpURLConnection.HTTP_OK) {
                val responseJson = JSONObject(responseText)
                val choices = responseJson.optJSONArray("choices")
                val content = if (choices != null && choices.length() > 0) {
                    choices.getJSONObject(0)
                        .optJSONObject("message")
                        ?.optString("content")
                        .orEmpty()
                } else {
                    ""
                }

                if (content.isBlank()) {
                    return@withContext AppResult.Error(
                        AppConstants.ErrorCode.AI_UNAVAILABLE,
                        "OpenAI ($targetModel) trả về nội dung rỗng",
                        httpStatus = responseCode
                    )
                }

                val usage = responseJson.optJSONObject("usage")
                val inputTokens = usage?.optInt("prompt_tokens", 0) ?: 0
                val outputTokens = usage?.optInt("completion_tokens", 0) ?: 0

                AppResult.Success(
                    AiResultDto(
                        rawText = cleanJsonFence(content),
                        provider = providerName,
                        model = targetModel,
                        inputTokens = inputTokens,
                        outputTokens = outputTokens
                    )
                )
            } else {
                val errorCode = if (responseCode == 429) {
                    AppConstants.ErrorCode.QUOTA_EXCEEDED
                } else {
                    AppConstants.ErrorCode.AI_UNAVAILABLE
                }
                Log.w(TAG, "OpenAI Fallback API lỗi HTTP $responseCode ($targetModel): $responseText")
                AppResult.Error(
                    code = errorCode,
                    message = "Lỗi kết nối server ($responseCode): $responseText",
                    httpStatus = responseCode
                )
            }
        } catch (e: SocketTimeoutException) {
            Log.w(TAG, "OpenAI Fallback timeout ($targetModel): ${e.message}")
            AppResult.Error(AppConstants.ErrorCode.NETWORK, "OpenAI timeout: ${e.message}")
        } catch (e: Exception) {
            Log.w(TAG, "OpenAI Fallback ngoại lệ ($targetModel): ${e.message}")
            AppResult.Error(AppConstants.ErrorCode.NETWORK, "Lỗi khi gọi API dự phòng: ${e.message}")
        }
    }

    private fun cleanJsonFence(raw: String): String =
        raw.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

    companion object {
        private const val TAG = "OpenAiProvider"
        const val VILAO_CHAT_COMPLETIONS_URL = "https://api.vilao.ai/v1/chat/completions"
        const val DEFAULT_OPENAI_VILAO_MODEL = "vgpt/gpt-6.1-sol"
        val DEFAULT_OPENAI_VILAO_KEY: String get() = com.aistudymentor.BuildConfig.OPENAI_API_KEY
    }
}
