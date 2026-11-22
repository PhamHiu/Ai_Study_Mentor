package com.aistudymentor.data.repository.sync

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.local.entity.QuizAttemptEntity
import com.aistudymentor.data.repository.SyncRepositoryImpl
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.SecureStorage
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A3a-M3 — `pullAll(latestSeq)`: bỏ qua loại không có gì mới (D9), trang trong 1 transaction rồi mới lưu con trỏ, dừng loại thiếu cha (11 Mục 2.5, 3.1, 3.10). */
class SyncPullTest {
    private lateinit var db: AppDatabase
    private lateinit var server: FakeSyncServer
    private lateinit var repo: SyncRepositoryImpl
    private lateinit var keep: SyncTestStorage
    private val iso = "2026-11-22T05:00:00Z"

    @Before fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        server = FakeSyncServer(); keep = SyncTestStorage(context)
        repo = SyncTestStorage.repository(context, db, server, keep.storage)
    }

    @After fun tearDown() { db.close(); keep.restore() }

    private fun cursor(entity: String) = keep.storage.getString(SecureStorage.KEY_PULL_CURSOR_PREFIX + entity)
    private fun setCursor(entity: String, v: Long) = keep.storage.putString(SecureStorage.KEY_PULL_CURSOR_PREFIX + entity, v.toString())
    private fun empty(after: Long) = FakeSyncServer.ok("""{"items":[],"nextAfter":$after,"hasMore":false}""")
    private fun conv(uid: String, seq: Long) =
        """{"uid":"$uid","rowVersion":1,"seq":$seq,"data":{"title":"T $uid","isFavorite":false,"createdAt":"$iso","updatedAt":"$iso"}}"""

    /** `latestSeq` đủ 10 loại như server trả: loại không nêu = 0 (không có gì mới). */
    private fun seq(vararg p: Pair<String, Long>) = SyncEntity.ORDER.associateWith { 0L } + p

    private fun pulled() = server.requests.filter { it.url.encodedPath == "/api/v1/sync/pull" }
        .map { it.url.queryParameter("entity") to it.url.queryParameter("after") }

    @Test fun t14_latestSeqKhongLonHonConTro_BoQua() = runBlocking {
        SyncEntity.ORDER.forEach { setCursor(it, 5) }
        server.handler = { _, _ -> empty(5) }

        assertEquals(SyncOutcome.OK, repo.pullAll(SyncEntity.ORDER.associateWith { if (it == SyncEntity.MESSAGE) 9L else 5L }))

        assertEquals("chỉ pull loại có seq mới", listOf(SyncEntity.MESSAGE to "5"), pulled())
    }

    @Test fun t15_hasMore_GoiTiep_LuuConTroSauMoiTrang() = runBlocking {
        server.handler = { req, _ ->
            when (req.url.queryParameter("entity") to req.url.queryParameter("after")) {
                SyncEntity.CONVERSATION to "0" -> FakeSyncServer.ok("""{"items":[${conv("c1", 3)}],"nextAfter":3,"hasMore":true}""")
                SyncEntity.CONVERSATION to "3" -> FakeSyncServer.ok("""{"items":[${conv("c2", 8)}],"nextAfter":8,"hasMore":false}""")
                else -> empty(0)
            }
        }

        repo.pullAll(seq(SyncEntity.CONVERSATION to 8L))

        assertEquals(listOf(SyncEntity.CONVERSATION to "0", SyncEntity.CONVERSATION to "3"), pulled())
        assertEquals("8", cursor(SyncEntity.CONVERSATION))
        assertTrue(db.conversationDao().findConversationByUid("c2") != null)
    }

    @Test fun t16_chuaCoCha_DungLoaiDo_KhongLuuConTro_LoaiSauVanChay() = runBlocking {
        server.handler = { req, _ ->
            when (req.url.queryParameter("entity")) {
                SyncEntity.MESSAGE -> FakeSyncServer.ok("""{"items":[{"uid":"m1","rowVersion":1,"seq":4,
                    "data":{"conversationUid":"c-chua-co","sender":"ai","content":"x","createdAt":"$iso"}}],"nextAfter":4,"hasMore":false}""")
                SyncEntity.FEEDBACK -> FakeSyncServer.ok("""{"items":[{"uid":"f1","rowVersion":1,"seq":6,
                    "data":{"category":"bug","content":"x","createdAt":"$iso"}}],"nextAfter":6,"hasMore":false}""")
                else -> empty(0)
            }
        }

        repo.pullAll(seq(SyncEntity.MESSAGE to 4L, SyncEntity.FEEDBACK to 6L))

        assertNull(cursor(SyncEntity.MESSAGE))
        assertEquals("6", cursor(SyncEntity.FEEDBACK))
    }

    @Test fun t17_conDongOutbox_GiuBanMay() = runBlocking {
        db.conversationDao().insertConversation(com.aistudymentor.data.local.entity.ConversationEntity(uid = "c1", title = "Tên máy",
            createdAt = 0, updatedAt = 0, rowVersion = 2))
        db.outboxDao().enqueue(SyncEntity.CONVERSATION, "c1", 2, now = 0)
        server.handler = { req, _ ->
            if (req.url.queryParameter("entity") == SyncEntity.CONVERSATION)
                FakeSyncServer.ok("""{"items":[${conv("c1", 3).replace("\"rowVersion\":1", "\"rowVersion\":5")}],"nextAfter":3,"hasMore":false}""")
            else empty(0)
        }

        repo.pullAll(seq(SyncEntity.CONVERSATION to 3L))

        assertEquals("Tên máy", db.conversationDao().findConversationByUid("c1")!!.title)
    }

    @Test fun t18_sauTrangXp_TinhLaiTongXpVaXpEarned_KhongGhiOutbox() = runBlocking {
        db.profileDao().insert(ProfileEntity(userUid = "u1", email = "a@b.c", totalXp = 0, level = 1, updatedAt = 0))
        val quizId = seedQuiz()
        db.attemptDao().insertAttempt(QuizAttemptEntity(uid = "a1", quizLocalId = quizId, status = "DONE", startedAt = 0))
        server.handler = { req, _ ->
            if (req.url.queryParameter("entity") == SyncEntity.XP) FakeSyncServer.ok("""{"items":[
                {"uid":"x1","rowVersion":1,"seq":2,"data":{"sourceType":"quiz","sourceRefUid":"a1","xpAmount":150,"createdAt":"$iso"}}],
                "nextAfter":2,"hasMore":false}""")
            else empty(0)
        }

        repo.pullAll(seq(SyncEntity.XP to 2L))

        val p = db.profileDao().get()!!
        assertEquals(150L, p.totalXp)
        assertTrue("level tính lại", p.level > 1)
        assertEquals(150, db.attemptDao().findAttemptByUid("a1")!!.xpEarned)
        assertEquals("số của server ⇒ không ghi Outbox", 0, db.outboxDao().countPending())
    }

    @Test fun t19_loiGiuaTrang_Rollback_GiuConTro() = runBlocking {
        setCursor(SyncEntity.CONVERSATION, 1)
        server.handler = { req, _ ->
            if (req.url.queryParameter("entity") == SyncEntity.CONVERSATION)
                FakeSyncServer.ok("""{"items":[${conv("c1", 3)},{"uid":"c2","rowVersion":1,"seq":4,"data":{"sai":"cấu trúc"}}],"nextAfter":4,"hasMore":false}""")
            else empty(0)
        }

        assertEquals(SyncOutcome.RETRY, repo.pullAll(seq(SyncEntity.CONVERSATION to 4L)))

        assertEquals("1", cursor(SyncEntity.CONVERSATION))
        assertNull("cả trang rollback", db.conversationDao().findConversationByUid("c1"))
    }

    @Test fun t19b_matMang_Retry() = runBlocking {
        server.handler = { _, _ -> FakeSyncServer.offline() }
        assertEquals(SyncOutcome.RETRY, repo.pullAll(seq(SyncEntity.PROFILE to 1L)))
    }

    private suspend fun seedQuiz(): Long {
        val gameId = db.gameDao().insertGame(com.aistudymentor.data.local.entity.GameEntity(uid = "g1", gameMode = "PRACTICE", createdAt = 0))
        return db.gameDao().insertQuiz(com.aistudymentor.data.local.entity.QuizEntity(uid = "q1", gameLocalId = gameId, totalPoints = 10.0,
            difficultyQuizzes = "EASY", xpReward = 20, createdAt = 0))
    }
}
