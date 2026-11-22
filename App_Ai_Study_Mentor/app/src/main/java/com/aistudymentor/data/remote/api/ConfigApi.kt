package com.aistudymentor.data.remote.api

import com.aistudymentor.data.remote.dto.common.ApiResponse
import com.aistudymentor.data.remote.dto.config.ConfigResponseDto
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

/** `ConfigApiController` của server (05, Mục 5.7). Chỉ Repository gọi (A3). */
interface ConfigApi {
    /** [version] = `config_version` app đang giữ; null (lần đầu) ⇒ server trả đủ `settings` + `rewards`. */
    @GET("api/v1/config")
    suspend fun getConfig(@Query("version") version: Long?): Response<ApiResponse<ConfigResponseDto>>
}
