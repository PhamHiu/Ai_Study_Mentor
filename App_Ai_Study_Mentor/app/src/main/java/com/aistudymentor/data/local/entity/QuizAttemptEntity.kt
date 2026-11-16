package com.aistudymentor.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Bảng `quiz_attempts` — 1 lượt làm bài (F27, F30, F46, F47; 06, Mục 6.1, 6.5). Người dùng chính: C.
 *
 * Tạo ngay khi BẮT ĐẦU làm (`IN_PROGRESS`) ⇒ thoát app giữa chừng vẫn làm tiếp được.
 * Chỉ vào Outbox khi đã nộp (`DONE`). Trạng thái backup không lưu cột: tra Outbox theo (`attempt`, uid).
 */
@Entity(
    tableName = "quiz_attempts",
    foreignKeys = [ForeignKey(
        entity = QuizEntity::class,
        parentColumns = ["local_id"], childColumns = ["quiz_local_id"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [
        Index(value = ["uid"], unique = true),
        Index(value = ["quiz_local_id", "status"])
    ]
)
data class QuizAttemptEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "local_id") val localId: Long = 0,

    val uid: String = UUID.randomUUID().toString(),

    /** Khi gửi lên server đổi thành `quizUid`. */
    @ColumnInfo(name = "quiz_local_id") val quizLocalId: Long,

    /** IN_PROGRESS | DONE */
    val status: String,

    /** Điểm máy chấm — KẾT QUẢ CHÍNH THỨC (server không chấm lại). */
    val score: Double? = null,

    /** `true` ở lượt được cộng XP quiz / practice (lượt đầu). */
    @ColumnInfo(name = "is_xp_rewarded") val isXpRewarded: Boolean = false,

    /** Bằng `uid` — giữ cột cho khớp ERD. */
    @ColumnInfo(name = "request_id") val requestId: String = uid,

    @ColumnInfo(name = "started_at") val startedAt: Long,

    @ColumnInfo(name = "completed_at") val completedAt: Long? = null,

    /** +1 khi nộp, chốt XP hoặc sửa "cần ôn lại" (R11), cùng transaction với Outbox. */
    @ColumnInfo(name = "row_version") val rowVersion: Int = 1,

    /** XP thực: null = chưa chốt; 0 = đã chốt không nhận XP; >0 = đã cộng. Ghi cùng ledger. */
    @ColumnInfo(name = "xp_earned") val xpEarned: Int? = null
)
