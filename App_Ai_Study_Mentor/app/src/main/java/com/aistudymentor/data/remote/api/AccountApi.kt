package com.aistudymentor.data.remote.api

import com.aistudymentor.data.remote.dto.account.UpdateFcmTokenRequestDto
import com.aistudymentor.data.remote.dto.common.ApiResponse
import kotlinx.serialization.json.JsonElement
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.PUT

/** `AccountApiController` của server (05, Mục 5.2). Chỉ `ISyncRepository` gọi. */
interface AccountApi {
    @PUT("api/v1/me/fcm-token")
    suspend fun updateFcmToken(@Body body: UpdateFcmTokenRequestDto): Response<ApiResponse<JsonElement>>
}
