package com.aistudymentor.data.remote.dto.common

import kotlinx.serialization.Serializable

/** Khớp định dạng backend { success, message, data, errorCode } — 06, Mục 11.1 */
@Serializable
data class ApiResponse<T>(
    val success: Boolean,
    val message: String? = null,
    val data: T? = null,
    val errorCode: String? = null
)
