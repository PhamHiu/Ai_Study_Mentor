package com.aistudymentor.utils

import com.aistudymentor.data.remote.dto.common.ApiResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import retrofit2.Response
import java.io.IOException

/**
 * Gọi Retrofit ⇒ [AppResult], đọc `errorCode` từ [ApiResponse] (06, Mục 11.2). Chỉ Repository dùng.
 * 401 ⇒ `UNAUTHORIZED` · 403 ⇒ `errorCode` server gửi (`ACCOUNT_LOCKED` / `FORBIDDEN`) · lỗi mạng ⇒ `NETWORK`.
 * 429 (rate limit, D7d — 11 Mục 3.8) ⇒ `NETWORK`: coi như mất mạng, lượt sau thử lại; giữ `httpStatus = 429`.
 */
suspend fun <T> safeApiCall(call: suspend () -> Response<ApiResponse<T>>): AppResult<T> =
    withContext(Dispatchers.IO) {
        try {
            val response = call()
            val body = response.body()
            if (response.isSuccessful && body?.success == true && body.data != null) {
                AppResult.Success(body.data)
            } else {
                toError(response)
            }
        } catch (e: IOException) {
            AppResult.Error(AppConstants.ErrorCode.NETWORK, "Không có kết nối mạng")
        } catch (e: Exception) {
            AppResult.Error(AppConstants.ErrorCode.UNKNOWN, "Có lỗi xảy ra, vui lòng thử lại")
        }
    }

/** Cho API không trả `data` (`PUT /me/fcm-token`). */
suspend fun safeApiCallNoData(call: suspend () -> Response<ApiResponse<JsonElement>>): AppResult<Unit> =
    when (val result = safeApiCall { call() }) {
        is AppResult.Error -> if (result.httpStatus in 200..299) AppResult.Success(Unit) else result
        is AppResult.Success -> AppResult.Success(Unit)
    }

private fun toError(response: Response<*>): AppResult.Error {
    val body = response.errorBody()?.string()?.let {
        runCatching { AppJson.decodeFromString<ApiResponse<JsonElement>>(it) }.getOrNull()
    }
    if (response.code() == 429) {
        return AppResult.Error(AppConstants.ErrorCode.NETWORK, "Máy chủ đang bận, sẽ thử lại sau", 429)
    }
    val code = body?.errorCode ?: when (response.code()) {
        401 -> AppConstants.ErrorCode.UNAUTHORIZED
        403 -> AppConstants.ErrorCode.FORBIDDEN
        in 200..299 -> AppConstants.ErrorCode.NO_DATA
        else -> AppConstants.ErrorCode.UNKNOWN
    }
    val message = body?.message ?: when (response.code()) {
        401 -> "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại"
        else -> "Có lỗi xảy ra (mã ${response.code()})"
    }
    return AppResult.Error(code, message, response.code())
}
