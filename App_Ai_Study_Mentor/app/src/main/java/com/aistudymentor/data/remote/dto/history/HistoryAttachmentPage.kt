package com.aistudymentor.data.remote.dto.history

import android.graphics.Bitmap

/** Kết quả cục bộ để hiển thị, không serialize/backup bitmap hoặc đường dẫn. */
data class HistoryAttachmentPage(
    val displayName: String,
    val mimeType: String,
    val bitmap: Bitmap?,
    val pageIndex: Int = 0,
    val pageCount: Int = 1
)
