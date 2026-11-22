package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.AppSettingEntity
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.LevelRewardEntity
import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.remote.dto.game.AiQuestionDto
import com.aistudymentor.sync.SyncScheduler
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

/**
 * A0-M3 — D2 (11, Mục 3.2) ở hồ sơ, XP, avatar, reward, lượt làm bài: sửa nhiều lần khi bản hiện tại CHƯA gửi
 * ⇒ `row_version` chỉ tăng 1 lần; Outbox `queued_version` = `row_version` bản ghi.
 */
class ProfileGameD2Test {
    private lateinit var db: AppDatabase
    private lateinit var account: AccountRepositoryImpl
    private lateinit var xp: GamificationRepositoryImpl
    private lateinit var game: GameRepositoryImpl
    private lateinit var chat: ChatRepositoryImpl
    private val now = Instant.parse("2026-11-22T05:00:00Z").toEpochMilli()
    private val userUid = UUID.randomUUID().toString()

    @Before fun setUp(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val clock = Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC)
        account = AccountRepositoryImpl(db, db.profileDao(), db.outboxDao(), SyncScheduler(context))
        xp = GamificationRepositoryImpl(db, db.gamificationDao(), db.profileDao(), db.configDao(), db.outboxDao(), clock) {}
        game = GameRepositoryImpl(db, db.gameDao(), db.attemptDao(), db.conversationDao(), db.outboxDao()) {}
        chat = ChatRepositoryImpl(context, db, db.conversationDao(), db.gamificationDao(), db.profileDao(), db.gameDao(),
            db.outboxDao(), clock) {}
        // Hồ sơ đã đồng bộ ở version 1 (không có dòng Outbox)
        db.profileDao().insert(ProfileEntity(userUid = userUid, email = "a0@example.com", urlAvt = "avatar://cu",
            updatedAt = now, rowVersion = 1))
        db.configDao().upsertAll(listOf(AppSettingEntity(AppConstants.ConfigKey.XP_LEVEL_THRESHOLDS, "[5,20]", now)))
        db.gamificationDao().upsertLevelRewards(listOf(LevelRewardEntity(1, 2, "Avatar", null, "avatar", "owl")))
    }

    @After fun tearDown() { db.close() }

    private suspend fun profileVersion() = db.profileDao().get()!!.rowVersion
    private suspend fun queued(entity: String, uid: String) = db.outboxDao().find(entity, uid)?.queuedVersion
    private suspend fun markSent(entity: String, uid: String) {
        val row = db.outboxDao().find(entity, uid)!!
        db.outboxDao().deleteIfSent(row.localId, row.queuedVersion)
    }

    // ── Hồ sơ ──

    @Test fun suaHoSo2Lan_KhiChuaGui_ChiTang1Lan() = runBlocking {
        account.saveProfile("An", AppConstants.EducationLevel.THPT, listOf("math"), null)
        account.saveProfile("Bình", AppConstants.EducationLevel.THPT, listOf("math", "physics"), null)

        assertEquals(2, profileVersion())
        assertEquals(2, queued(SyncEntity.PROFILE, userUid))
        assertEquals("Bình", db.profileDao().get()!!.displayName)
    }

    @Test fun congXp2Lan_HoSoChiTang1Lan_XpVanLa2Dong() = runBlocking {
        xp.addXp(AppConstants.XpSourceType.CHAT, UUID.randomUUID().toString(), 3)
        xp.addXp(AppConstants.XpSourceType.CHAT, UUID.randomUUID().toString(), 3)

        assertEquals(6L, db.profileDao().get()!!.totalXp)
        assertEquals(2, profileVersion())
        assertEquals(2, queued(SyncEntity.PROFILE, userUid))
    }

    @Test fun suaHoSo_RoiDoiAvatar_KhiChuaGui_ChiTang1Lan() = runBlocking {
        account.saveProfile("An", AppConstants.EducationLevel.THPT, listOf("math"), null)   // ⇒ 2, PENDING

        assertTrue(xp.equipAvatar(null) is AppResult.Success)                              // đổi avatar ⇒ vẫn 2

        assertEquals(null, db.profileDao().get()!!.urlAvt)
        assertEquals(2, profileVersion())
        assertEquals(2, queued(SyncEntity.PROFILE, userUid))
    }

    @Test fun suaHoSo_SauKhiDaGui_TangTiep() = runBlocking {
        account.saveProfile("An", AppConstants.EducationLevel.THPT, listOf("math"), null)
        markSent(SyncEntity.PROFILE, userUid)

        account.saveProfile("Bình", AppConstants.EducationLevel.THPT, listOf("math"), null)

        assertEquals(3, profileVersion())
        assertEquals(3, queued(SyncEntity.PROFILE, userUid))
    }

    // ── Reward ──

    @Test fun moKhoaRoiNhanReward_KhiChuaGui_GiuVersion1() = runBlocking {
        xp.addXp(AppConstants.XpSourceType.CHAT, UUID.randomUUID().toString(), 5)          // lên cấp 2 ⇒ mở reward (v1, PENDING)
        val reward = db.gamificationDao().findUserReward(1)!!

        assertTrue(xp.claimReward(1) is AppResult.Success)

        val claimed = db.gamificationDao().findUserReward(1)!!
        assertEquals(AppConstants.RewardStatus.CLAIMED, claimed.status)
        assertEquals(1, claimed.rowVersion)                                                // server chưa có bản nào
        assertEquals(1, queued(SyncEntity.USER_REWARD, reward.uid))
    }

    @Test fun nhanReward_SauKhiBanMoKhoaDaGui_TangMot() = runBlocking {
        xp.addXp(AppConstants.XpSourceType.CHAT, UUID.randomUUID().toString(), 5)
        val reward = db.gamificationDao().findUserReward(1)!!
        markSent(SyncEntity.USER_REWARD, reward.uid)

        xp.claimReward(1)

        assertEquals(2, db.gamificationDao().findUserReward(1)!!.rowVersion)
        assertEquals(2, queued(SyncEntity.USER_REWARD, reward.uid))
    }

    // ── Lượt làm bài ──

    private suspend fun submittedAttempt(): Pair<Long, Long> {
        val conv = db.conversationDao().insertConversation(ConversationEntity(title = "Cộng", subject = "MATH", createdAt = now, updatedAt = now))
        val quizId = (chat.savePracticeFromChat(conv, "Phép cộng", "EASY", listOf(
            AiQuestionDto("1 + 1 = ?", "MULTIPLE_CHOICE", listOf("2", "3", "4", "5"), "A", difficulty = "EASY"),
            AiQuestionDto("2 + 2 = ?", "SHORT_ANSWER", correctAnswer = "4", difficulty = "EASY")
        )) as AppResult.Success).data
        val question = game.getQuestions(quizId).first()
        val attempt = game.startAttempt(quizId)
        assertTrue(game.submitAttempt(attempt.localId, 10.0, isXpRewarded = true, xpEarned = null, completedAt = now) is AppResult.Success)
        return attempt.localId to question.localId
    }

    @Test fun nopBai_RoiChotXp_AttemptChiTang1Lan() = runBlocking {
        val (attemptId, _) = submittedAttempt()                                            // lần đầu vào Outbox ⇒ 2
        val uid = db.attemptDao().getAttempt(attemptId)!!.uid

        assertTrue(xp.settleAttemptXp(attemptId, AppConstants.XpSourceType.PRACTICE, 5) is AppResult.Success)

        assertEquals(2, db.attemptDao().getAttempt(attemptId)!!.rowVersion)
        assertEquals(2, queued(SyncEntity.ATTEMPT, uid))
    }

    @Test fun canGhiNho2Lan_SauKhiDaGui_ChiTang1Lan() = runBlocking {
        val (attemptId, questionId) = submittedAttempt()
        val uid = db.attemptDao().getAttempt(attemptId)!!.uid
        markSent(SyncEntity.ATTEMPT, uid)                                                  // bản 2 đã lên server

        game.setNeedRemember(attemptId, questionId, true)
        game.setNeedRemember(attemptId, questionId, false)

        assertEquals(3, db.attemptDao().getAttempt(attemptId)!!.rowVersion)                // D4 + D2: 1 version mới
        assertEquals(3, queued(SyncEntity.ATTEMPT, uid))
    }
}
