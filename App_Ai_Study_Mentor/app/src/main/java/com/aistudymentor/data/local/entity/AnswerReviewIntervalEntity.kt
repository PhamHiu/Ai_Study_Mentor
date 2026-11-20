package com.aistudymentor.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * D/F31: khoảng đọc lại cục bộ, bất biến, không chứa nội dung.
 * Chưa có hợp đồng server: không giả loại Outbox. Không FK tới message để giữ thống kê khi xóa nguồn.
 */
@Entity(tableName = "answer_review_intervals", indices = [
    Index(value = ["uid"], unique = true), Index(value = ["user_uid", "started_at"])
])
data class AnswerReviewIntervalEntity(
    val uid: String,
    @ColumnInfo(name = "user_uid") val userUid: String,
    @ColumnInfo(name = "message_uid") val messageUid: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "ended_at") val endedAt: Long,
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "local_id") val localId: Long = 0
)
