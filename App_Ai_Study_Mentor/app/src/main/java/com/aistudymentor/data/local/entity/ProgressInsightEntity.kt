package com.aistudymentor.data.local.entity

import androidx.room.*

/** D/F32: cache cục bộ, mỗi tài khoản tối đa 3 kỳ; xóa cùng users, không có Outbox/server. */
@Entity(tableName = "progress_insight_cache",
    foreignKeys = [ForeignKey(entity = ProfileEntity::class, parentColumns = ["user_uid"],
        childColumns = ["user_uid"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["uid"], unique = true), Index(value = ["user_uid", "period"], unique = true)])
data class ProgressInsightEntity(
    val uid: String,
    @ColumnInfo(name = "user_uid") val userUid: String,
    val period: String,
    @ColumnInfo(name = "from_millis") val fromMillis: Long?,
    @ColumnInfo(name = "until_millis") val untilMillis: Long?,
    val fingerprint: String,
    @ColumnInfo(name = "content_json") val contentJson: String,
    @ColumnInfo(name = "generated_at") val generatedAt: Long,
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "local_id") val localId: Long = 0
)
