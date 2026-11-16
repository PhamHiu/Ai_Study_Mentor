package com.aistudymentor.data.remote.dto.account

import kotlinx.serialization.Serializable

/** Body của `PUT /api/v1/me/fcm-token` (05, Mục 5.8). Khớp `DTOs/Account/UpdateFcmTokenRequestDto.cs` của server. */
@Serializable
data class UpdateFcmTokenRequestDto(val fcmToken: String)
