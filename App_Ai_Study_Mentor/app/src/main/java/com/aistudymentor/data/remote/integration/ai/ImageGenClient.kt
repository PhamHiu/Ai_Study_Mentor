package com.aistudymentor.data.remote.integration.ai

import com.aistudymentor.BuildConfig
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sinh ẢNH THẬT qua Vilao (`POST /v1/images/generations`, giao thức giống OpenAI Images).
 * Model chữ không tạo được ảnh — đây là model ảnh riêng. Trả về **URL** ảnh (Coil tải thẳng).
 * Sinh ảnh chậm (~45s) nên dùng OkHttpClient timeout dài riêng.
 */
@Singleton
class ImageGenClient @Inject constructor() {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    /** Tạo ảnh từ [prompt] bằng khóa [apiKey] (cấu hình server, bản debug lấy `local.properties`); trả URL ảnh hoặc lỗi. */
    suspend fun generate(prompt: String, apiKey: String): AppResult<String> = withContext(Dispatchers.IO) {
        val key = apiKey
        if (key.isBlank()) {
            return@withContext AppResult.Error(AppConstants.ErrorCode.AI_UNAVAILABLE, "Chưa cấu hình khóa tạo ảnh.")
        }
        try {
            val payload = JSONObject()
                .put("model", BuildConfig.IMAGE_MODEL)
                .put("prompt", prompt.trim().take(1000))
                .toString()
            val request = Request.Builder()
                .url(IMAGES_URL)
                .addHeader("Authorization", "Bearer $key")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext AppResult.Error(AppConstants.ErrorCode.AI_UNAVAILABLE, "Tạo ảnh lỗi (HTTP ${resp.code}).")
                }
                val url = JSONObject(text).optJSONArray("data")?.optJSONObject(0)?.optString("url").orEmpty()
                if (url.isBlank()) {
                    AppResult.Error(AppConstants.ErrorCode.AI_UNAVAILABLE, "Không nhận được ảnh từ máy chủ.")
                } else {
                    AppResult.Success(url)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            AppResult.Error(AppConstants.ErrorCode.AI_UNAVAILABLE, "Tạo ảnh lỗi: ${e.message}")
        }
    }

    companion object {
        const val IMAGES_URL = "https://api.vilao.ai/v1/images/generations"
    }
}
