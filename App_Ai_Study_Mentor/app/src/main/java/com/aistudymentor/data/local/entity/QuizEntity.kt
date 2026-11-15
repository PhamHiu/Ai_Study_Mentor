package com.aistudymentor.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Bảng `quizzes` — 1 màn của game (F21–F27; 06, Mục 6.1). Người dùng chính: C.
 *
 * Giá trị suy ra KHÔNG lưu (R6): `source` (= games.game_mode), `mode` (= có time_limit_minutes hay không),
 * `total_questions` (= COUNT câu hỏi), điểm cao nhất / đã làm (= truy vấn quiz_attempts).
 */
@Entity(
    tableName = "quizzes",
    foreignKeys = [ForeignKey(
        entity = GameEntity::class,
        parentColumns = ["local_id"], childColumns = ["game_local_id"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [
        Index(value = ["game_local_id"]),
        Index(value = ["uid"], unique = true)
    ]
)
data class QuizEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "local_id") val localId: Long = 0,

    val uid: String = UUID.randomUUID().toString(),

    @ColumnInfo(name = "game_local_id") val gameLocalId: Long,

    /** "chủ đề + Màn 1/2/3" | "Exam" | "Practice" */
    val title: String? = null,

    /** STANDARD 100/200/300; EXAM/PRACTICE = tổng điểm câu hỏi. */
    @ColumnInfo(name = "total_points") val totalPoints: Double,

    /** Có giá trị ⇒ bài CÓ GIỜ (EXAM); `null` ⇒ không giờ. */
    @ColumnInfo(name = "time_limit_minutes") val timeLimitMinutes: Int? = null,

    /** `AppConstants.Difficulty`: EASY | MEDIUM | HARD | MIXED */
    @ColumnInfo(name = "difficulty_quizzes") val difficultyQuizzes: String,

    /** XP khi hoàn thành màn (20/40/60/50 — cấu hình `xp.stage_reward`). */
    @ColumnInfo(name = "xp_reward") val xpReward: Int,

    @ColumnInfo(name = "created_at") val createdAt: Long
)
