package com.aistudymentor.data.remote.integration.ai

import ai.koog.prompt.dsl.prompt
import ai.koog.prompt.executor.clients.openai.OpenAIChatParams
import ai.koog.prompt.executor.clients.openai.OpenAIClientSettings
import ai.koog.prompt.executor.clients.openai.OpenAILLMClient
import ai.koog.prompt.executor.llms.MultiLLMPromptExecutor
import ai.koog.http.client.KoogHttpClient
import ai.koog.http.client.ktor.fromKtorClient
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.sse.SSE
import io.ktor.client.request.header
import io.ktor.client.request.url
import ai.koog.prompt.llm.LLMCapability
import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.streaming.StreamFrame
import ai.koog.agents.core.agent.AIAgent
import ai.koog.agents.core.agent.config.AIAgentConfig
import ai.koog.agents.core.dsl.extension.WholeHistoryCompressionStrategy
import ai.koog.agents.ext.agent.HistoryCompressionConfig
import ai.koog.agents.ext.agent.singleRunStrategyWithHistoryCompression
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lớp gọi LLM qua khung **Koog** (JetBrains) tới endpoint OpenAI-compatible của Vilao.
 * Dùng cho DeepSeek (chỉ văn bản). Giữ nguyên cách tắt "suy nghĩ" để không mất tốc độ:
 * gửi thêm trường `thinking: {type: disabled}` qua [OpenAIChatParams.additionalProperties].
 *
 * Mỗi (khóa + baseUrl) tạo 1 client dùng lại; model tùy chỉnh theo id DeepSeek trên Vilao.
 */
@Singleton
class KoogChatClient @Inject constructor() {

    private val executors = ConcurrentHashMap<String, MultiLLMPromptExecutor>()

    /**
     * Koog trên Android KHÔNG tự tìm được HTTP client qua classpath ⇒ dựng ktor-OkHttp tường minh,
     * nhúng sẵn `Authorization: Bearer <key>` rồi bọc bằng [fromKtorClient].
     */
    private fun executorFor(apiKey: String): MultiLLMPromptExecutor =
        executors.getOrPut(apiKey) {
            val ktor = HttpClient(OkHttp) {
                install(SSE) // Koog nhận chữ theo luồng qua Server-Sent Events
                defaultRequest {
                    url("$VILAO_BASE_URL/") // path tương đối "v1/chat/completions" ghép vào đây
                    header("Authorization", "Bearer $apiKey")
                }
            }
            val koogHttp = KoogHttpClient.fromKtorClient(VILAO_BASE_URL, KotlinLogging.logger {}, ktor)
            val client = OpenAILLMClient(OpenAIClientSettings(baseUrl = VILAO_BASE_URL), koogHttp)
            MultiLLMPromptExecutor(client)
        }

    private fun modelFor(modelId: String): LLModel =
        LLModel(
            provider = LLMProvider.OpenAI,
            id = modelId,
            capabilities = listOf(
                LLMCapability.Completion,
                LLMCapability.Temperature,
                // Bắt buộc để Koog chấp nhận OpenAIChatParams (endpoint /chat/completions của Vilao).
                LLMCapability.OpenAIEndpoint.Completions
            )
        )

    /**
     * Nhận câu trả lời theo luồng (streaming). Trả về toàn văn khi xong.
     * [onDelta] được gọi với từng đoạn chữ MỚI (bỏ phần "suy nghĩ" của model).
     */
    suspend fun stream(
        apiKey: String,
        systemPrompt: String,
        userPrompt: String,
        modelId: String,
        maxTokens: Int?,
        temperature: Double = 0.2,
        disableThinking: Boolean = true,
        onDelta: (suspend (String) -> Unit)? = null
    ): AppResult<String> = withContext(Dispatchers.IO) {
        val params = OpenAIChatParams(
            temperature = temperature,
            maxTokens = maxTokens,
            additionalProperties = if (disableThinking) {
                mapOf<String, JsonElement>("thinking" to buildJsonObject { put("type", "disabled") })
            } else {
                emptyMap()
            }
        )
        val builtPrompt = prompt(id = "chat", params = params) {
            if (systemPrompt.isNotBlank()) system(systemPrompt)
            user(userPrompt)
        }
        val sb = StringBuilder()
        var ended = false
        try {
            executorFor(apiKey).executeStreaming(builtPrompt, modelFor(modelId)).collect { frame ->
                when (frame) {
                    is StreamFrame.TextDelta -> {
                        sb.append(frame.text)
                        onDelta?.invoke(frame.text)
                    }
                    is StreamFrame.End -> ended = true
                    else -> Unit
                }
            }
            AppResult.Success(sb.toString())
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            // Cổng Vilao gửi thêm 1 gói thống kê token {"choices":[],"usage":…} SAU gói kết thúc, thiếu id/model/created
            // ⇒ Koog đọc lỗi dù câu trả lời đã đủ. Đã nhận xong thì giữ câu trả lời, không bỏ đi gọi lại từ đầu.
            if (sb.isNotBlank() && (ended || isTrailingUsageChunkError(e))) {
                AppResult.Success(sb.toString())
            } else {
                AppResult.Error(AppConstants.ErrorCode.AI_UNAVAILABLE, "Koog/DeepSeek lỗi: ${e.message}")
            }
        }
    }

    private fun isTrailingUsageChunkError(e: Exception): Boolean {
        val msg = e.message.orEmpty()
        return msg.contains("ChatCompletionStreamResponse") && msg.contains("missing")
    }

    private fun chatParams(maxTokens: Int?, temperature: Double = 0.2, disableThinking: Boolean = true) =
        OpenAIChatParams(
            temperature = temperature,
            maxTokens = maxTokens,
            additionalProperties = if (disableThinking) {
                mapOf<String, JsonElement>("thinking" to buildJsonObject { put("type", "disabled") })
            } else {
                emptyMap()
            }
        )

    /**
     * Agent Koog ĐẦY ĐỦ cho hội thoại DÀI: nạp lịch sử thô vào prompt, nén bằng [WholeHistoryCompressionStrategy]
     * (một bản tóm tắt TL;DR) rồi mới trả lời ⇒ giữ bối cảnh mà không gửi lại toàn bộ lịch sử.
     * Bản này chưa stream (node trả toàn văn); hội thoại ngắn vẫn dùng [stream].
     */
    suspend fun answerWithAgent(
        apiKey: String,
        systemPrompt: String,
        priorTurns: List<ChatTurn>,
        question: String,
        modelId: String,
        maxTokens: Int?
    ): AppResult<String> = withContext(Dispatchers.IO) {
        try {
            val model = modelFor(modelId)
            val seeded = prompt(id = "chat", params = chatParams(maxTokens)) {
                if (systemPrompt.isNotBlank()) system(systemPrompt)
                for (t in priorTurns) {
                    if (t.fromUser) user(t.text) else assistant(t.text)
                }
            }
            val config = AIAgentConfig(prompt = seeded, model = model, maxAgentIterations = 10)
            // Chỉ nén khi lịch sử đã dài (≥ COMPRESS_THRESHOLD tin) ⇒ hội thoại ngắn không tốn thêm lượt tóm tắt.
            val compression = HistoryCompressionConfig(
                { it.messages.size >= COMPRESS_THRESHOLD },
                WholeHistoryCompressionStrategy,
                model
            )
            val strat = singleRunStrategyWithHistoryCompression(compression, true)
            val agent = AIAgent(executorFor(apiKey), config, strat)
            AppResult.Success(agent.run(question))
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            AppResult.Error(AppConstants.ErrorCode.AI_UNAVAILABLE, "Koog agent lỗi: ${e.message}")
        }
    }

    /** Một lượt hội thoại đã lưu để nạp vào agent Koog. */
    data class ChatTurn(val fromUser: Boolean, val text: String)

    companion object {
        const val VILAO_BASE_URL = "https://api.vilao.ai"
        /** Từ số tin nhắn này trở lên mới nén lịch sử (mỗi lượt gồm 2 tin: hỏi + đáp). */
        const val COMPRESS_THRESHOLD = 12
    }
}
