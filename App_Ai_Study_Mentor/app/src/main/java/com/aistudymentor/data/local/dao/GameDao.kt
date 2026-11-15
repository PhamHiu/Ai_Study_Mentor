package com.aistudymentor.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.aistudymentor.data.local.entity.GameEntity
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.local.entity.QuizEntity
import kotlinx.coroutines.flow.Flow

/**
 * Dao KHUNG của nhóm game: `games` · `quizzes` · `questions` (06, Mục 3). Chủ: C.
 * Game không sửa sau khi tạo ⇒ chỉ có thêm / đọc. C thêm truy vấn ở khối C; D thêm truy vấn đọc ở khối D.
 */
@Dao
interface GameDao {

    // ── Cơ bản (A tạo) ───────────────────────────────────────────────────

    @Insert
    suspend fun insertGame(game: GameEntity): Long

    @Insert
    suspend fun insertQuiz(quiz: QuizEntity): Long

    @Insert
    suspend fun insertQuestions(questions: List<QuestionEntity>): List<Long>

    @Query("SELECT * FROM games WHERE uid = :uid")
    suspend fun findGameByUid(uid: String): GameEntity?

    /** Thư viện game, mới tạo trước. */
    @Query("SELECT * FROM games ORDER BY created_at DESC")
    fun observeGames(): Flow<List<GameEntity>>

    /** Các màn của 1 game. */
    @Query("SELECT * FROM quizzes WHERE game_local_id = :gameLocalId ORDER BY local_id ASC")
    fun observeQuizzes(gameLocalId: Long): Flow<List<QuizEntity>>

    @Query("SELECT * FROM quizzes WHERE local_id = :quizLocalId")
    suspend fun getQuiz(quizLocalId: Long): QuizEntity?

    /** Câu hỏi của 1 màn theo thứ tự hiển thị. */
    @Query("SELECT * FROM questions WHERE quiz_local_id = :quizLocalId ORDER BY position ASC")
    suspend fun getQuestions(quizLocalId: Long): List<QuestionEntity>

    // ── C: thêm truy vấn ở đây (@Transaction lưu trọn gói, @Relation quiz + câu hỏi…) ──

    // ── D: thêm truy vấn đọc ở đây ──
}
