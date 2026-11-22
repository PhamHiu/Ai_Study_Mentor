package com.aistudymentor.data.repository.sync

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.NotificationEntity
import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.local.entity.UserLevelRewardEntity
import com.aistudymentor.data.remote.dto.record.NotificationDto
import com.aistudymentor.data.remote.dto.record.ProfileDto
import com.aistudymentor.data.remote.dto.record.UserRewardDto
import com.aistudymentor.data.remote.dto.sync.SyncItemDto
import com.aistudymentor.utils.AppConstants.RewardStatus
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppJson
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant

/** A2-M4 — `profile`, `user_reward` (khớp theo `rewardId`, GHI NHỚ #12), `notification` (field server sở hữu, P6). */
class ProfileRewardNotificationSyncHandlerTest {
    private lateinit var db: AppDatabase
    private lateinit var profile: ProfileSyncHandler
    private lateinit var reward: UserRewardSyncHandler
    private lateinit var notification: NotificationSyncHandler
    private val t = Instant.parse("2026-11-22T05:00:00Z").toEpochMilli()
    private val iso = "2026-11-22T05:00:00Z"
    private val iso2 = "2026-11-22T06:00:00Z"

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        profile = ProfileSyncHandler(db); reward = UserRewardSyncHandler(db); notification = NotificationSyncHandler(db)
    }

    @After fun tearDown() { db.close() }

    private inline fun <reified T> item(uid: String, dto: T, version: Int) =
        SyncItemDto(uid = uid, rowVersion = version, seq = 10, data = AppJson.encodeToJsonElement(dto))

    private fun deleted(uid: String, version: Int) = SyncItemDto(uid = uid, rowVersion = version, deleted = true, seq = 11, data = JsonObject(emptyMap()))

    private suspend fun pending(entity: String, uid: String) = db.outboxDao().find(entity, uid)

    // ── profile ──

    @Test fun t28_profile_loadChange_DungField_KhongGuiNull() = runBlocking {
        db.profileDao().insert(ProfileEntity(userUid = "u1", email = "a@b.c", displayName = "An", educationLevel = "THPT",
            subjects = listOf("MATH"), urlAvt = null, totalXp = 120, level = 3, currentStreak = 2, longestStreak = 5, updatedAt = t, rowVersion = 4))

        val change = profile.loadChange("u1")!!

        assertEquals(SyncEntity.PROFILE to 4, change.entity to change.rowVersion)
        assertEquals(ProfileDto(displayName = "An", educationLevel = "THPT", subjects = listOf("MATH"), level = 3, currentStreak = 2,
            longestStreak = 5, updatedAt = iso), AppJson.decodeFromJsonElement(ProfileDto.serializer(), change.data))
        assertFalse("không gửi field null / server sở hữu", change.data.jsonObject.keys.any { it in setOf("urlAvt", "email", "totalXp") })
        assertNull(profile.loadChange("nguoi-khac"))
    }

    @Test fun t29_profile_serverMoiHon_GhiDe_KhongGhiTotalXp_NhanEmail() = runBlocking {
        db.profileDao().insert(ProfileEntity(userUid = "u1", email = "cu@b.c", displayName = "An", totalXp = 120, level = 3, updatedAt = t, rowVersion = 2))

        profile.applyPulled(item("u1", ProfileDto(displayName = "Bình", educationLevel = "THCS", level = 4, updatedAt = iso2,
            email = "moi@b.c", totalXp = 999), version = 3), hasPendingChange = false)

        val p = db.profileDao().get()!!
        assertEquals(listOf<Any?>("Bình", "THCS", 4, "moi@b.c", 3), listOf(p.displayName, p.educationLevel, p.level, p.email, p.rowVersion))
        assertEquals("totalXp tính lại từ xp_ledger, không lấy của server", 120L, p.totalXp)
    }

    @Test fun t29b_profile_conOutbox_ChiNhanEmail() = runBlocking {
        db.profileDao().insert(ProfileEntity(userUid = "u1", email = "cu@b.c", displayName = "Tên máy", updatedAt = t, rowVersion = 2))

        profile.applyPulled(item("u1", ProfileDto(displayName = "Tên server", updatedAt = iso2, email = "moi@b.c"), version = 5), hasPendingChange = true)

        val p = db.profileDao().get()!!
        assertEquals(listOf<Any?>("Tên máy", "moi@b.c", 2), listOf(p.displayName, p.email, p.rowVersion))
    }

    @Test fun t29c_profile_bangVersionGiongNoiDung_ChiKhacFieldServer_KhongGhi() = runBlocking {
        // D9: server trả thêm email / totalXp — không được coi là "khác nội dung"
        db.profileDao().insert(ProfileEntity(userUid = "u1", email = "a@b.c", displayName = "An", updatedAt = t, rowVersion = 2))

        val before = db.profileDao().get()!!
        // JSON đúng dạng server: ghi đủ field null / mặc định (app tự dựng thì bỏ) ⇒ vẫn phải coi là GIỐNG
        val raw = """{"displayName":"An","educationLevel":null,"explanationStyle":null,"subjects":[],"urlAvt":null,"level":1,
            "currentStreak":0,"longestStreak":0,"updatedAt":"$iso","email":"a@b.c","totalXp":50}"""
        profile.applyPulled(SyncItemDto(uid = "u1", rowVersion = 2, seq = 10, data = AppJson.parseToJsonElement(raw)), false)

        assertEquals(before, db.profileDao().get())
    }

    // ── user_reward ──

    @Test fun t30_reward_trungRewardIdKhacUid_NhanUidServer_XoaOutboxCu() = runBlocking {
        db.gamificationDao().insertUserReward(UserLevelRewardEntity(uid = "uid-may", rewardId = 7, status = RewardStatus.UNCLAIMED, unlockedAt = t))
        db.outboxDao().enqueue(SyncEntity.USER_REWARD, "uid-may", 1, now = t)

        reward.applyPulled(item("uid-server", UserRewardDto(7, RewardStatus.UNCLAIMED, iso), version = 1), hasPendingChange = false)

        val r = db.gamificationDao().findUserReward(7)!!
        assertEquals("uid-server", r.uid)
        assertNull(pending(SyncEntity.USER_REWARD, "uid-may"))
        assertNull(pending(SyncEntity.USER_REWARD, "uid-server"))
        assertEquals(1, db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM user_level_rewards").use { it.moveToFirst(); it.getInt(0) })
    }

    @Test fun t30b_reward_mayDaNhanChuaGui_ServerChuaNhan_GiuDaNhan_XepGuiTheoUidServer() = runBlocking {
        db.gamificationDao().insertUserReward(UserLevelRewardEntity(uid = "uid-may", rewardId = 7, status = RewardStatus.CLAIMED,
            unlockedAt = t, claimedAt = t + 5, rowVersion = 2))
        db.outboxDao().enqueue(SyncEntity.USER_REWARD, "uid-may", 2, now = t)

        reward.applyPulled(item("uid-server", UserRewardDto(7, RewardStatus.UNCLAIMED, iso), version = 1), hasPendingChange = false)

        val r = db.gamificationDao().findUserReward(7)!!
        assertEquals(listOf<Any?>("uid-server", RewardStatus.CLAIMED, t + 5, 2), listOf(r.uid, r.status, r.claimedAt, r.rowVersion))
        assertNull(pending(SyncEntity.USER_REWARD, "uid-may"))
        assertEquals(2, pending(SyncEntity.USER_REWARD, "uid-server")!!.queuedVersion)
    }

    @Test fun t31_reward_daNhanKhongLuiVeChuaNhan() = runBlocking {
        db.gamificationDao().insertUserReward(UserLevelRewardEntity(uid = "r1", rewardId = 7, status = RewardStatus.CLAIMED,
            unlockedAt = t, claimedAt = t + 5, rowVersion = 2))

        reward.applyPulled(item("r1", UserRewardDto(7, RewardStatus.UNCLAIMED, iso), version = 3), hasPendingChange = false)

        val r = db.gamificationDao().findUserReward(7)!!
        assertEquals(RewardStatus.CLAIMED to t + 5, r.status to r.claimedAt)
    }

    @Test fun t31b_reward_mayChuaCo_Them() = runBlocking {
        assertTrue(reward.applyPulled(item("r1", UserRewardDto(9, RewardStatus.CLAIMED, iso, claimedAt = iso2), version = 2), false))

        val r = db.gamificationDao().findUserReward(9)!!
        assertEquals(listOf<Any?>("r1", RewardStatus.CLAIMED, t, t + 3_600_000, 2), listOf(r.uid, r.status, r.unlockedAt, r.claimedAt, r.rowVersion))
    }

    // ── notification ──

    @Test fun t32_notification_them_VaConOutbox_GiuIsReadMay() = runBlocking {
        notification.applyPulled(item("n1", NotificationDto("system", "Tiêu đề", "Nội dung", isRead = false, sentAt = iso, createdAt = iso), 1), false)
        assertEquals("Tiêu đề", db.notificationDao().findByUid("n1")!!.title)

        db.notificationDao().markRead("n1", version = 2)                                // vừa đọc ở máy, chưa gửi
        notification.applyPulled(item("n1", NotificationDto("system", "Tiêu đề sửa", "Nội dung", isRead = false, sentAt = iso, createdAt = iso), 3), true)

        val n = db.notificationDao().findByUid("n1")!!
        assertEquals(listOf<Any?>("Tiêu đề sửa", true, 2), listOf(n.title, n.isRead, n.rowVersion))
    }

    @Test fun t33_notification_adminXoa_XoaMayVaOutbox() = runBlocking {
        db.notificationDao().insert(NotificationEntity(uid = "n1", type = "system", title = "T", body = "B", createdAt = t))
        db.outboxDao().enqueue(SyncEntity.NOTIFICATION, "n1", 2, now = t)

        assertTrue(notification.applyPulled(deleted("n1", 3), hasPendingChange = true))

        assertNull(db.notificationDao().findByUid("n1"))
        assertNull(pending(SyncEntity.NOTIFICATION, "n1"))
    }
}
