package com.aistudymentor.data.repository

import com.aistudymentor.data.local.entity.GameEntity
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.local.entity.QuizAnswerEntity
import com.aistudymentor.data.local.entity.QuizAttemptEntity
import com.aistudymentor.data.local.entity.QuizEntity

/*
 * Kiểu dữ liệu trao đổi giữa UseCase và `IGameRepository` (nhóm Game — chủ: C).
 */

/**
 * 1 màn chuẩn bị lưu: [quiz] với `gameLocalId = 0` và [questions] với `quizLocalId = 0` —
 * Repository tự điền khóa thật khi lưu trọn gói.
 */
data class NewStage(val quiz: QuizEntity, val questions: List<QuestionEntity>)

/** Kết quả lưu trọn gói game: `local_id` của game và của từng màn (theo thứ tự). */
data class SavedGame(val gameLocalId: Long, val quizLocalIds: List<Long>)

/** Nguồn để tạo Practice từ 1 hội thoại (đọc từ bảng của B, chỉ đọc). */
data class PracticeSource(
    val conversationLocalId: Long,
    val title: String?,
    val subject: String?,
    /** Tóm tắt hội thoại — luôn chứa đề bài gốc (06, Mục 6.1). */
    val summary: String?
)

/** Đủ dữ liệu cho màn Kết quả của 1 lượt làm. */
data class AttemptDetail(
    val attempt: QuizAttemptEntity,
    val quiz: QuizEntity,
    val game: GameEntity,
    val questions: List<QuestionEntity>,
    val answers: List<QuizAnswerEntity>
)
