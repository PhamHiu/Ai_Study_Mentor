package com.aistudymentor.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.aistudymentor.data.local.entity.GameEntity
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.local.entity.QuizEntity
import kotlinx.coroutines.flow.Flow

/**
 * Dao KHUNG của nhóm game: `games` · `quizzes` · `questions` (06, Mục 3). Chủ: C.
 * Game không sửa sau khi tạo ⇒ chỉ có thêm / đọc / xóa cả game. C thêm truy vấn ở khối C; D thêm truy vấn đọc ở khối D.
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

    /** Game theo `local_id`. */
    @Query("SELECT * FROM games WHERE local_id = :gameLocalId")
    suspend fun getGame(gameLocalId: Long): GameEntity?

    /** Game chứa màn [quizLocalId] (để biết STANDARD / EXAM / PRACTICE khi làm bài, cộng XP). */
    @Query("SELECT g.* FROM games g JOIN quizzes q ON q.game_local_id = g.local_id WHERE q.local_id = :quizLocalId")
    suspend fun getGameOfQuiz(quizLocalId: Long): GameEntity?

    /** Các màn của 1 game theo thứ tự tạo (Màn 1, 2, 3). */
    @Query("SELECT * FROM quizzes WHERE game_local_id = :gameLocalId ORDER BY local_id ASC")
    suspend fun getQuizzes(gameLocalId: Long): List<QuizEntity>

    /** Thư viện game: mọi màn của mọi game + số liệu làm bài; game mới tạo trước. Room tự phát lại khi bảng đổi. */
    @Query("$QUIZ_STATS_SQL ORDER BY g.created_at DESC, g.local_id DESC, q.local_id ASC")
    fun observeQuizStats(): Flow<List<QuizStatsRow>>

    /** Các màn của 1 game + số liệu làm bài (bản đồ màn). */
    @Query("$QUIZ_STATS_SQL WHERE g.local_id = :gameLocalId ORDER BY q.local_id ASC")
    fun observeQuizStatsOfGame(gameLocalId: Long): Flow<List<QuizStatsRow>>

    /**
     * Xóa 1 game. Khóa ngoại `CASCADE` tự xóa theo: các màn (`quizzes`), câu hỏi (`questions`),
     * lượt làm (`quiz_attempts`) và câu trả lời (`quiz_answers`). Trả số dòng đã xóa (0 ⇒ không còn game đó).
     */
    @Query("DELETE FROM games WHERE local_id = :gameLocalId")
    suspend fun deleteGame(gameLocalId: Long): Int

    /** Pull ghi đè game (bảng CHA: UPDATE theo khóa, không REPLACE ⇒ không CASCADE xóa quiz / lượt làm). */
    @Update
    suspend fun updateGame(game: GameEntity)

    /** Đối chiếu tải lại toàn bộ (11 Mục 3.7). */
    @Query("SELECT uid FROM games")
    suspend fun getAllGameUids(): List<String>

    /** Pull lượt làm: tra quiz cha theo `quizUid`. */
    @Query("SELECT * FROM quizzes WHERE uid = :uid")
    suspend fun findQuizByUid(uid: String): QuizEntity?

    // ── D: thêm truy vấn đọc ở đây ──
}
