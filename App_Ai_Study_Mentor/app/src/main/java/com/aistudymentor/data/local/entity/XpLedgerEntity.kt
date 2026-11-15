package com.aistudymentor.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Bảng `xp_ledger` — nhật ký từng lần cộng XP (F33, F34, F37; 06, Mục 6.1). Người dùng chính: D.
 *
 * Nguồn để tính `users.total_xp` (= SUM xp_amount), streak (theo ngày có dòng) và kiểm tra "1 lần / ngày"
 * của `review`, `retake`. Bảng chỉ thêm ⇒ không có `row_version`. Đồng bộ loại `xp` (server tính bảng xếp hạng).
 */
@Entity(
    tableName = "xp_ledger",
    indices = [
        Index(value = ["uid"], unique = true),
        Index(value = ["source_type", "source_ref_uid", "created_at"])   // kiểm tra đã cộng XP hôm nay chưa
    ]
)
data class XpLedgerEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "local_id") val localId: Long = 0,

    val uid: String = UUID.randomUUID().toString(),

    /** chat | practice | quiz | review | retake */
    @ColumnInfo(name = "source_type") val sourceType: String,

    /** `uid` của tin nhắn / bài làm / hội thoại sinh ra XP. */
    @ColumnInfo(name = "source_ref_uid") val sourceRefUid: String,

    @ColumnInfo(name = "xp_amount") val xpAmount: Int,

    @ColumnInfo(name = "created_at") val createdAt: Long
)
