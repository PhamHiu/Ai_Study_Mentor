package com.aistudymentor.data.repository.sync

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.AppSettingEntity
import com.aistudymentor.data.repository.SyncRepositoryImpl
import com.aistudymentor.utils.AppConstants.ConfigKey
import com.aistudymentor.utils.AppConstants.ErrorCode
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A3a-M1 — `refreshConfig()`: `GET /config?version=` ⇒ thay `app_settings` + `level_rewards` khi đổi; trả `latestSeq` (05 Mục 5.7, 11 Mục 2.5). */
class SyncConfigTest {
    private lateinit var db: AppDatabase
    private lateinit var server: FakeSyncServer
    private lateinit var repo: SyncRepositoryImpl
    private lateinit var keep: SyncTestStorage

    @Before fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        server = FakeSyncServer()
        keep = SyncTestStorage(context)
        repo = SyncTestStorage.repository(context, db, server, keep.storage)
    }

    @After fun tearDown() { db.close(); keep.restore() }

    private val full = """{"changed":true,"version":12,"latestSeq":{"message":7,"profile":0},
        "settings":{"ai.primary_model":"deepseek-v5","quota.chat_per_day":30},
        "rewards":[{"rewardId":1,"levelRequired":2,"rewardName":"Mèo","rewardType":"avatar","rewardValue":"cat"}]}"""

    private suspend fun setting(key: String) = db.configDao().get(key)?.settingValue

    @Test fun t01_lanDau_GhiToanBo_LuuVersion() = runBlocking {
        server.handler = { _, _ -> FakeSyncServer.ok(full) }

        val res = repo.refreshConfig()

        assertNull("lần đầu không gửi version", server.requests.single().url.queryParameter("version"))
        assertEquals(mapOf("message" to 7L, "profile" to 0L), (res as AppResult.Success).data)
        assertEquals("\"deepseek-v5\"", setting("ai.primary_model"))
        assertEquals("30", setting("quota.chat_per_day"))
        assertEquals("12", setting(ConfigKey.CONFIG_VERSION))
        assertEquals("cat", db.gamificationDao().getRewardsThroughLevel(Int.MAX_VALUE).single { it.rewardId == 1L }.rewardValue)
    }

    @Test fun t02_khongDoi_KhongGhi_VanTraLatestSeq() = runBlocking {
        db.configDao().upsertAll(listOf(AppSettingEntity(ConfigKey.CONFIG_VERSION, "12", 0), AppSettingEntity("ai.primary_model", "\"cu\"", 0)))
        server.handler = { _, _ -> FakeSyncServer.ok("""{"changed":false,"version":12,"latestSeq":{"message":9}}""") }

        val res = repo.refreshConfig()

        assertEquals("12", server.requests.single().url.queryParameter("version"))
        assertEquals(mapOf("message" to 9L), (res as AppResult.Success).data)
        assertEquals("\"cu\"", setting("ai.primary_model"))
    }

    @Test fun t03_doi_ThayToanBo_KhoaCuBiXoa() = runBlocking {
        db.configDao().upsertAll(listOf(AppSettingEntity(ConfigKey.CONFIG_VERSION, "11", 0), AppSettingEntity("ai.gemini_api_key", "\"cu\"", 0)))
        server.handler = { _, _ -> FakeSyncServer.ok(full) }

        repo.refreshConfig()

        assertNull("khóa server không còn trả ⇒ xóa", setting("ai.gemini_api_key"))
        assertEquals("12", setting(ConfigKey.CONFIG_VERSION))
    }

    @Test fun t04_matMang_GiuCauHinhCu_TraNetwork() = runBlocking {
        db.configDao().upsertAll(listOf(AppSettingEntity("ai.primary_model", "\"cu\"", 0)))
        server.handler = { _, _ -> FakeSyncServer.offline() }

        val res = repo.refreshConfig()

        assertEquals(ErrorCode.NETWORK, (res as AppResult.Error).code)
        assertEquals("\"cu\"", setting("ai.primary_model"))
    }

    @Test fun t05_biKhoa_TraAccountLocked_KhongDungRoom() = runBlocking {
        db.configDao().upsertAll(listOf(AppSettingEntity("ai.primary_model", "\"cu\"", 0)))
        server.handler = { _, _ -> FakeSyncServer.error(403, ErrorCode.ACCOUNT_LOCKED) }

        val res = repo.refreshConfig()

        assertTrue(res is AppResult.Error && res.code == ErrorCode.ACCOUNT_LOCKED)
        assertEquals("\"cu\"", setting("ai.primary_model"))
    }
}
