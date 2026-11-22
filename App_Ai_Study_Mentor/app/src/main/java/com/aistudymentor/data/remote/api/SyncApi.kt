package com.aistudymentor.data.remote.api

import com.aistudymentor.data.remote.dto.common.ApiResponse
import com.aistudymentor.data.remote.dto.sync.SyncPullResponseDto
import com.aistudymentor.data.remote.dto.sync.SyncPushRequestDto
import com.aistudymentor.data.remote.dto.sync.SyncPushResultDto
import com.aistudymentor.utils.AppConstants
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

/** `SyncApiController` của server (11, Mục 2.6; 05, Mục 5.3–5.4). Chỉ `ISyncRepository` gọi. */
interface SyncApi {
    /** Tối đa 100 mục, cha trước con. HTTP 200 kể cả khi có mục lỗi — xem `status` từng mục. */
    @POST("api/v1/sync/push")
    suspend fun push(@Body body: SyncPushRequestDto): Response<ApiResponse<SyncPushResultDto>>

    /** Bản ghi có `sync_seq > after`, tăng dần, gồm cả bản đã xóa (06 Mục 10, bước 2). */
    @GET("api/v1/sync/pull")
    suspend fun pull(
        @Query("entity") entity: String,
        @Query("after") after: Long,
        @Query("limit") limit: Int = AppConstants.Sync.PULL_LIMIT
    ): Response<ApiResponse<SyncPullResponseDto>>
}
