package com.aistudymentor.data.remote.api

import com.aistudymentor.data.remote.dto.common.ApiResponse
import com.aistudymentor.data.remote.dto.gamification.LeaderboardDto
import retrofit2.Response
import retrofit2.http.GET

/** `LeaderboardApiController` của server (05, Mục 5.8; F37). Chỉ Repository gọi, không lưu Room. */
interface LeaderboardApi {
    @GET("api/v1/leaderboard")
    suspend fun getLeaderboard(): Response<ApiResponse<LeaderboardDto>>
}
