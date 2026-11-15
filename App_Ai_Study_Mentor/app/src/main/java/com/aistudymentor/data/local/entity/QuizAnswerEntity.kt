package com.aistudymentor.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Bảng `quiz_answers` — câu trả lời của 1 câu hỏi trong 1 lượt làm (F27, F30; 06, Mục 6.1). Người dùng chính: C.
 *
 * Chỉ có khóa cục bộ: được gửi KÈM loại `attempt` (khớp với câu hỏi theo `uid` của câu hỏi).
 */
@Entity(
    tableName = "quiz_answers",
    foreignKeys = [ForeignKey(
        entity = QuizAttemptEntity::class,
        parentColumns = ["local_id"], childColumns = ["attempt_local_id"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [
        Index(value = ["attempt_local_id", "question_local_id"], unique = true),   // mỗi câu 1 câu trả lời / lượt
        Index(value = ["question_local_id"])
    ]
)
data class QuizAnswerEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "local_id") val localId: Long = 0,

    @ColumnInfo(name = "attempt_local_id") val attemptLocalId: Long,

    /** `questions.local_id` — có chỉ mục, không khóa ngoại cứng. */
    @ColumnInfo(name = "question_local_id") val questionLocalId: Long,

    @ColumnInfo(name = "selected_answer") val selectedAnswer: String? = null,

    /** Máy chấm bằng QuizGrader. */
    @ColumnInfo(name = "is_correct") val isCorrect: Boolean,

    @ColumnInfo(name = "points_earned") val pointsEarned: Double,

    /** Người dùng tích "cần ôn lại". */
    @ColumnInfo(name = "need_remember") val needRemember: Boolean = false
)
