package com.aistudymentor.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Bảng `questions` — câu hỏi của 1 màn, lưu ĐỦ ĐỂ CHẤM TRÊN MÁY (OD-14; F24–F27; 06, Mục 6.1). Người dùng chính: C.
 *
 * Bảo mật (R10): [correctAnswer] chỉ hiện trên UI SAU KHI người dùng đã trả lời câu đó.
 */
@Entity(
    tableName = "questions",
    foreignKeys = [ForeignKey(
        entity = QuizEntity::class,
        parentColumns = ["local_id"], childColumns = ["quiz_local_id"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [
        Index(value = ["quiz_local_id", "position"]),
        Index(value = ["uid"], unique = true)
    ]
)
data class QuestionEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "local_id") val localId: Long = 0,

    val uid: String = UUID.randomUUID().toString(),

    @ColumnInfo(name = "quiz_local_id") val quizLocalId: Long,

    @ColumnInfo(name = "question_text") val questionText: String,

    /** `AppConstants.QuestionType`: MULTIPLE_CHOICE | FILL_BLANK | SHORT_ANSWER */
    @ColumnInfo(name = "question_type") val questionType: String,

    // Chỉ có với trắc nghiệm
    @ColumnInfo(name = "option_a") val optionA: String? = null,
    @ColumnInfo(name = "option_b") val optionB: String? = null,
    @ColumnInfo(name = "option_c") val optionC: String? = null,
    @ColumnInfo(name = "option_d") val optionD: String? = null,

    /** Đáp án đúng — KHÔNG hiện trước khi người dùng trả lời. */
    @ColumnInfo(name = "correct_answer") val correctAnswer: String,

    /** Các đáp án chấp nhận thêm (điền chỗ trống, trả lời ngắn) — lưu JSON qua Converters. */
    @ColumnInfo(name = "accepted_answers") val acceptedAnswers: List<String> = emptyList(),

    /** Giải thích, hiện ngay sau khi trả lời (F27). */
    val explanation: String? = null,

    /** Độ khó riêng của câu: EASY | MEDIUM | HARD */
    @ColumnInfo(name = "difficulty_questions") val difficultyQuestions: String,

    /** EASY 10 · MEDIUM 20 · HARD 30 */
    val points: Double,

    /** Thứ tự hiển thị trong màn. */
    val position: Int
)
