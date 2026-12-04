package com.aistudymentor.data.remote.integration.ai

import com.aistudymentor.data.remote.dto.ai.AiChatDoneDto
import com.aistudymentor.data.remote.dto.ai.AiChatRequestDto
import com.aistudymentor.data.remote.dto.ai.AiDeltaDto
import com.aistudymentor.data.remote.dto.ai.AiImageRequestDto
import com.aistudymentor.data.remote.dto.ai.AiImageResultDto
import com.aistudymentor.data.remote.dto.common.ApiResponse
import com.aistudymentor.utils.AppConstants.ErrorCode
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.serializer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Gọi AI QUA SERVER (document/project_structure/12): `POST /api/v1/ai/chat` (SSE) và `/api/v1/ai/image`.
 * Dùng client có token Supabase (`AuthInterceptor`); khóa AI chỉ nằm trên server, app không còn gọi nhà cung cấp AI.
 * Server tự chọn model, chuyển dự phòng, kiểm quota và ghi `ai_usage_logs`.
 */
class ServerAiClient(client: OkHttpClient, private val json: Json, baseUrl: String) {

    private val base = baseUrl.trimEnd('/')

    /** Bỏ log BODY (đọc hết body trước khi trả ⇒ mất hiện chữ dần); chờ lâu hơn vì server có thể chuyển sang model dự phòng. */
    private val http = client.newBuilder()
        .apply { interceptors().removeAll { it is HttpLoggingInterceptor } }
        .readTimeout(STREAM_READ_TIMEOUT_S, TimeUnit.SECONDS)
        .build()

    /** Stream câu trả lời: mỗi đoạn chữ ⇒ [onDelta]; server đổi model giữa chừng ⇒ [onRestart] (xóa chữ dở). */
    suspend fun chat(
        request: AiChatRequestDto,
        onDelta: suspend (String) -> Unit,
        onRestart: suspend () -> Unit
    ): AppResult<AiChatDoneDto> = withContext(Dispatchers.IO) {
        val call = Request.Builder().url("$base/api/v1/ai/chat")
            .header("Accept", "text/event-stream")
            .post(json.encodeToString(AiChatRequestDto.serializer(), request).toRequestBody(JSON))
            .build()
        try {
            http.newCall(call).execute().use { resp ->
                if (resp.code != 200) return@withContext httpError(resp)
                val reader = resp.body?.charStream()?.buffered() ?: return@withContext lost()
                var event = ""
                val data = StringBuilder()
                while (true) {
                    val line = reader.readLine() ?: break
                    when {
                        line.startsWith("event:") -> event = line.substring(6).trim()
                        line.startsWith("data:") -> data.append(line.substring(5).trim())
                        line.isEmpty() && event.isNotEmpty() -> {
                            val payload = data.toString()
                            when (event) {
                                "delta" -> onDelta(json.decodeFromString(AiDeltaDto.serializer(), payload).text)
                                "restart" -> onRestart()
                                "done" -> return@withContext AppResult.Success(json.decodeFromString(AiChatDoneDto.serializer(), payload))
                                "error" -> return@withContext apiError(payload, resp.code)
                            }
                            event = ""
                            data.clear()
                        }
                    }
                }
                lost()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            AppResult.Error(ErrorCode.NETWORK, NETWORK_MESSAGE)
        } catch (_: Exception) {
            AppResult.Error(ErrorCode.AI_UNAVAILABLE, UNREADABLE_MESSAGE)
        }
    }

    /** Tạo ảnh minh họa ⇒ URL ảnh + log server đã ghi. */
    suspend fun image(prompt: String): AppResult<AiImageResultDto> = withContext(Dispatchers.IO) {
        val call = Request.Builder().url("$base/api/v1/ai/image")
            .post(json.encodeToString(AiImageRequestDto.serializer(), AiImageRequestDto(prompt)).toRequestBody(JSON))
            .build()
        try {
            http.newCall(call).execute().use { resp ->
                if (resp.code != 200) return@withContext httpError(resp)
                val body = json.decodeFromString(ApiResponse.serializer(AiImageResultDto.serializer()), resp.body?.string().orEmpty())
                body.data?.let { AppResult.Success(it) } ?: AppResult.Error(ErrorCode.AI_UNAVAILABLE, body.message ?: "Không nhận được ảnh.")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            AppResult.Error(ErrorCode.NETWORK, NETWORK_MESSAGE)
        } catch (_: Exception) {
            AppResult.Error(ErrorCode.AI_UNAVAILABLE, "Tạo ảnh chưa thành công, vui lòng thử lại.")
        }
    }

    /** Lỗi trước khi stream: server trả `ApiResponse` JSON (400 / 429 quota / 503); không body (401, 429 rate limit) ⇒ đoán theo mã. */
    private fun httpError(resp: Response): AppResult.Error {
        val text = resp.body?.string().orEmpty()
        if (text.isNotBlank() && text.trimStart().startsWith("{")) return apiError(text, resp.code)
        return when (resp.code) {
            401 -> AppResult.Error(ErrorCode.UNAUTHORIZED, "Phiên đăng nhập đã hết hạn, hãy đăng nhập lại.", resp.code)
            403 -> AppResult.Error(ErrorCode.ACCOUNT_LOCKED, "Tài khoản đã bị khóa.", resp.code)
            429 -> AppResult.Error(ErrorCode.AI_UNAVAILABLE, "Bạn gửi quá nhanh, vui lòng đợi một chút rồi thử lại.", resp.code)
            else -> AppResult.Error(ErrorCode.AI_UNAVAILABLE, "Máy chủ AI lỗi (HTTP ${resp.code}).", resp.code)
        }
    }

    private fun apiError(payload: String, status: Int): AppResult.Error {
        val body = runCatching { json.decodeFromString(ApiResponse.serializer(serializer<JsonElement>()), payload) }.getOrNull()
        return AppResult.Error(body?.errorCode ?: ErrorCode.AI_UNAVAILABLE, body?.message ?: "Máy chủ AI lỗi.", status)
    }

    private fun lost() = AppResult.Error(ErrorCode.NETWORK, "Mất kết nối khi đang nhận câu trả lời, vui lòng thử lại.")

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()
        /** Server chờ tối đa 20 s / model rồi mới chuyển dự phòng ⇒ app chờ dài hơn. */
        const val STREAM_READ_TIMEOUT_S = 60L
        // DEF-01: học sinh chỉ thấy câu dễ hiểu; chi tiết kỹ thuật đã có trong ai_usage_logs trên server
        const val NETWORK_MESSAGE = "Không kết nối được máy chủ, kiểm tra mạng rồi thử lại."
        const val UNREADABLE_MESSAGE = "Câu trả lời bị lỗi khi truyền về, vui lòng thử lại."
    }
}
