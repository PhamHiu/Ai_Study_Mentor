package com.aistudymentor.data.local.dao

import com.aistudymentor.utils.AppConstants.AttemptStatus

/**
 * 1 dòng kết quả truy vấn thống kê 1 màn (quiz) kèm thông tin game của nó — dùng cho thư viện game và
 * bản đồ màn (F21–F23). KHÔNG phải bảng: Room tự map cột → thuộc tính theo tên. Chủ: C.
 *
 * Mọi số liệu "đã làm / điểm cao nhất / đang làm dở" đều SUY RA từ `quiz_attempts` + `quiz_answers` (R6),
 * không lưu cột riêng.
 */
data class QuizStatsRow(
    val gameLocalId: Long,
    val gameMode: String,
    val topic: String?,
    val gameCreatedAt: Long,
    val conversationLocalId: Long?,

    val quizLocalId: Long,
    val quizTitle: String?,
    val totalPoints: Double,
    val timeLimitMinutes: Int?,
    val difficulty: String,
    val xpReward: Int,

    /** Số câu hỏi của màn. */
    val questionCount: Int,
    /** Các loại câu hỏi có trong màn, nối bằng dấu phẩy (vd `MULTIPLE_CHOICE,FILL_BLANK`). */
    val questionTypes: String?,

    /** Số lượt đã nộp. */
    val doneCount: Int,
    /** Điểm cao nhất trong các lượt đã nộp (`null` nếu chưa nộp lượt nào). */
    val bestScore: Double?,
    /** Số câu đúng của lượt điểm cao nhất. */
    val bestCorrect: Int?,
    /** Lượt nộp gần nhất — mở màn Kết quả khi bấm màn đã xong. */
    val lastDoneAttemptLocalId: Long?,
    /** XP đã nhận ở lượt đầu (lượt được thưởng). */
    val rewardedXp: Int?,

    /** Lượt đang làm dở (nếu có) và số câu đã trả lời trong lượt đó. */
    val inProgressAttemptLocalId: Long?,
    val inProgressAnswered: Int
)

/** Câu SELECT dùng chung cho các truy vấn trả [QuizStatsRow] (ghép thêm WHERE / ORDER BY ở Dao). */
internal const val QUIZ_STATS_SQL = """
SELECT g.local_id AS gameLocalId, g.game_mode AS gameMode, g.topic AS topic, g.created_at AS gameCreatedAt,
       g.conversation_local_id AS conversationLocalId,
       q.local_id AS quizLocalId, q.title AS quizTitle, q.total_points AS totalPoints,
       q.time_limit_minutes AS timeLimitMinutes, q.difficulty_quizzes AS difficulty, q.xp_reward AS xpReward,
       (SELECT COUNT(*) FROM questions qs WHERE qs.quiz_local_id = q.local_id) AS questionCount,
       (SELECT GROUP_CONCAT(DISTINCT qs.question_type) FROM questions qs WHERE qs.quiz_local_id = q.local_id) AS questionTypes,
       (SELECT COUNT(*) FROM quiz_attempts t
          WHERE t.quiz_local_id = q.local_id AND t.status = '${AttemptStatus.DONE}') AS doneCount,
       (SELECT MAX(t.score) FROM quiz_attempts t
          WHERE t.quiz_local_id = q.local_id AND t.status = '${AttemptStatus.DONE}') AS bestScore,
       (SELECT COUNT(*) FROM quiz_answers a WHERE a.is_correct = 1 AND a.attempt_local_id =
          (SELECT t.local_id FROM quiz_attempts t
             WHERE t.quiz_local_id = q.local_id AND t.status = '${AttemptStatus.DONE}'
             ORDER BY t.score DESC, t.completed_at DESC LIMIT 1)) AS bestCorrect,
       (SELECT t.local_id FROM quiz_attempts t
          WHERE t.quiz_local_id = q.local_id AND t.status = '${AttemptStatus.DONE}'
          ORDER BY t.completed_at DESC LIMIT 1) AS lastDoneAttemptLocalId,
       (SELECT t.xp_earned FROM quiz_attempts t
          WHERE t.quiz_local_id = q.local_id AND t.is_xp_rewarded = 1 LIMIT 1) AS rewardedXp,
       (SELECT t.local_id FROM quiz_attempts t
          WHERE t.quiz_local_id = q.local_id AND t.status = '${AttemptStatus.IN_PROGRESS}' LIMIT 1) AS inProgressAttemptLocalId,
       (SELECT COUNT(*) FROM quiz_answers a JOIN quiz_attempts t ON a.attempt_local_id = t.local_id
          WHERE t.quiz_local_id = q.local_id AND t.status = '${AttemptStatus.IN_PROGRESS}'
            AND a.selected_answer IS NOT NULL) AS inProgressAnswered
FROM games g JOIN quizzes q ON q.game_local_id = g.local_id
"""
