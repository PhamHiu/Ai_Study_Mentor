package com.aistudymentor.data.repository.sync

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.XpLedgerEntity
import com.aistudymentor.data.remote.dto.record.AttemptDto
import com.aistudymentor.data.remote.dto.record.GameBundleDto
import com.aistudymentor.data.remote.dto.sync.SyncItemDto
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppJson
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant

/** A2-M6 — `game` (trọn gói quiz + câu hỏi) và `attempt` (+ câu trả lời, `xp_earned` tính lại — GHI NHỚ #13). */
class GameAttemptSyncHandlerTest {
    private lateinit var db: AppDatabase
    private lateinit var game: GameSyncHandler
    private lateinit var attempt: AttemptSyncHandler
    private val t = Instant.parse("2026-11-22T05:00:00Z").toEpochMilli()
    private val iso = "2026-11-22T05:00:00Z"

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        game = GameSyncHandler(db); attempt = AttemptSyncHandler(db)
    }

    @After fun tearDown() { db.close() }

    private inline fun <reified T> item(uid: String, dto: T, version: Int = 1) =
        SyncItemDto(uid = uid, rowVersion = version, seq = 10, data = AppJson.encodeToJsonElement(dto))

    private fun deleted(uid: String, version: Int) = SyncItemDto(uid = uid, rowVersion = version, deleted = true, seq = 11, data = JsonObject(emptyMap()))

    private fun question(uid: String, position: Int) = GameBundleDto.QuestionDto(uid = uid, questionText = "Câu $position", questionType = "MCQ",
        optionA = "1", optionB = "2", correctAnswer = "A", difficultyQuestions = "EASY", points = 5.0, position = position)

    private fun bundle(conversationUid: String? = null, topic: String = "Phân số") = GameBundleDto(conversationUid = conversationUid,
        gameMode = "PRACTICE", topic = topic, createdAt = iso, quizzes = listOf(GameBundleDto.QuizDto(uid = "q1", title = "Đề 1",
            totalPoints = 10.0, difficultyQuizzes = "EASY", xpReward = 20, createdAt = iso, questions = listOf(question("k2", 2), question("k1", 1)))))

    private fun attemptDto(status: String = "DONE", answers: Boolean = true) = AttemptDto(quizUid = "q1", status = status, score = 5.0,
        isXpRewarded = true, requestId = "a1", startedAt = iso, completedAt = iso,
        answers = if (answers) listOf(AttemptDto.AnswerDto("k1", "A", true, 5.0), AttemptDto.AnswerDto("k2", "B", false, 0.0, needRemember = true)) else emptyList())

    private fun count(table: String) = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use { it.moveToFirst(); it.getInt(0) }

    // 40 + 41
    @Test fun t40_41_game_themTronGoi_VaLoadChangeDungThuTuPosition() = runBlocking {
        val convId = db.conversationDao().insertConversation(ConversationEntity(uid = "c1", createdAt = t, updatedAt = t))
        assertTrue(game.applyPulled(item("g1", bundle(conversationUid = "c1")), false))

        val g = db.gameDao().findGameByUid("g1")!!
        assertEquals(convId, g.conversationLocalId)
        assertEquals(listOf("k1", "k2"), db.gameDao().getQuestions(db.gameDao().getQuizzes(g.localId).single().localId).map { it.uid })

        val change = game.loadChange("g1")!!
        val dto = AppJson.decodeFromJsonElement(GameBundleDto.serializer(), change.data)
        assertEquals(1, change.rowVersion)
        assertEquals("c1", dto.conversationUid)
        assertEquals(listOf("k1", "k2"), dto.quizzes.single().questions.map { it.uid })
    }

    @Test fun t41b_game_khongCoHoiThoai_VanThem() = runBlocking {
        assertTrue(game.applyPulled(item("g1", bundle(conversationUid = null)), false))
        assertNull(db.gameDao().findGameByUid("g1")!!.conversationLocalId)
    }

    @Test fun t41c_game_hoiThoaiChuaCo_TraFalse() = runBlocking {
        assertFalse(game.applyPulled(item("g1", bundle(conversationUid = "c-chua-co")), false))
        assertEquals(0, count("games"))
    }

    // 42
    @Test fun t42_game_ghiDe_LuotLamConNguyen() = runBlocking {
        game.applyPulled(item("g1", bundle()), false)
        attempt.applyPulled(item("a1", attemptDto()), false)

        game.applyPulled(item("g1", bundle(topic = "Phân số (sửa)")), false)     // bằng version, khác nội dung (chạm D1)

        assertEquals("Phân số (sửa)", db.gameDao().findGameByUid("g1")!!.topic)
        assertEquals(1, count("quiz_attempts"))
        assertEquals(2, count("quiz_answers"))
    }

    // 43
    @Test fun t43_attempt_chuaCoQuiz_TraFalse() = runBlocking {
        assertFalse(attempt.applyPulled(item("a1", attemptDto()), false))
        assertEquals(0, count("quiz_attempts"))
    }

    // 44
    @Test fun t44_attempt_khoiPhuc_XpEarnedTuXpLedger_VaCauTraLoi() = runBlocking {
        game.applyPulled(item("g1", bundle()), false)
        db.gamificationDao().insertXp(XpLedgerEntity(sourceType = "quiz", sourceRefUid = "a1", xpAmount = 20, createdAt = t))

        assertTrue(attempt.applyPulled(item("a1", attemptDto(), version = 2), false))

        val a = db.attemptDao().findAttemptByUid("a1")!!
        assertEquals(listOf<Any?>("DONE", 5.0, true, 2, 20), listOf(a.status, a.score, a.isXpRewarded, a.rowVersion, a.xpEarned))
        val answers = db.attemptDao().getAnswers(a.localId).sortedBy { it.pointsEarned }
        assertEquals(listOf(false to true, true to false), answers.map { it.isCorrect to it.needRemember })

        val back = AppJson.decodeFromJsonElement(AttemptDto.serializer(), attempt.loadChange("a1")!!.data)
        assertEquals(attemptDto().answers.toSet(), back.answers.toSet())
    }

    @Test fun t44b_xpVeSauAttempt_RefreshTinhLaiXpEarned() = runBlocking {
        // thứ tự đồng bộ: attempt (4) trước xp (5) ⇒ lúc khôi phục lượt làm chưa có xp_ledger
        game.applyPulled(item("g1", bundle()), false)
        attempt.applyPulled(item("a1", attemptDto()), false)
        assertNull(db.attemptDao().findAttemptByUid("a1")!!.xpEarned)

        db.gamificationDao().insertXp(XpLedgerEntity(sourceType = "quiz", sourceRefUid = "A1", xpAmount = 20, createdAt = t))
        db.attemptDao().refreshXpEarnedFromLedger()

        assertEquals(20, db.attemptDao().findAttemptByUid("a1")!!.xpEarned)
    }

    // 45
    @Test fun t45_game_daXoa_XoaGoiVaLuotLamVaOutbox() = runBlocking {
        game.applyPulled(item("g1", bundle()), false)
        attempt.applyPulled(item("a1", attemptDto()), false)
        db.outboxDao().enqueue(SyncEntity.GAME, "g1", 1, now = t)
        db.outboxDao().enqueue(SyncEntity.ATTEMPT, "a1", 2, now = t)

        assertTrue(game.applyPulled(deleted("g1", 2), hasPendingChange = true))

        listOf("games", "quizzes", "questions", "quiz_attempts", "quiz_answers").forEach { assertEquals(it, 0, count(it)) }
        assertNull(db.outboxDao().find(SyncEntity.GAME, "g1"))
        assertNull(db.outboxDao().find(SyncEntity.ATTEMPT, "a1"))
    }

    @Test fun t45b_attempt_daXoa_XoaLuotVaOutbox_ChuaCoThiBoQua() = runBlocking {
        game.applyPulled(item("g1", bundle()), false)
        attempt.applyPulled(item("a1", attemptDto()), false)
        db.outboxDao().enqueue(SyncEntity.ATTEMPT, "a1", 2, now = t)

        assertTrue(attempt.applyPulled(deleted("a1", 3), true))
        assertTrue(attempt.applyPulled(deleted("a-khong-co", 3), false))

        assertEquals(0, count("quiz_attempts"))
        assertNull(db.outboxDao().find(SyncEntity.ATTEMPT, "a1"))
    }
}
