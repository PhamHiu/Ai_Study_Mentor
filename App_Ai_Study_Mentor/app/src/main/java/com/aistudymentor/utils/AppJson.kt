package com.aistudymentor.utils

import kotlinx.serialization.json.Json

/** Cấu hình kotlinx Json dùng chung (Retrofit, Room Converters, AI) */
val AppJson = Json {
    ignoreUnknownKeys = true      // backend thêm field mới không làm app lỗi
    explicitNulls = false
    coerceInputValues = true
}
