package com.aistudymentor.data.repository.sync

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.FeedbackEntity
import com.aistudymentor.data.repository.SyncRepositoryImpl
import com.aistudymentor.utils.AppConstants.ErrorCode
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.SecureStorage
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A3a-M5 — `runSync()`: dọn ⇒ cấu hình ⇒ FCM ⇒ push ⇒ pull ⇒ lưu `last_sync_at` / `last_sync_error` (11 Mục 2.5, 3.9, 3.10). */
class SyncRunTest {
    private lateinit var db: AppDatabase
    private lateinit var server: FakeSyncServer
    private lateinit var repo: SyncRepositoryImpl
    private lateinit var keep: SyncTestStorage
    private val day = 24 * 60 * 60 * 1000L

    @Before fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        server = FakeSyncServer(); keep = SyncTestStorage(context)
        repo = SyncTestStorage.repository(context, db, server, keep.storage)
    }

    @After fun tearDown() { db.close(); keep.restore() }

    private fun store(key: String) = keep.storage.getString(key)
    private val seqAll5 = SyncEntity.ORDER.joinToString(",") { "\"$it\":5" }

    /** Server bình thường: config không đổi (latestSeq = [seq]), push APPLIED tất cả, pull rỗng, FCM ok. */
    private fun normalServer(seq: String = seqAll5) {
        server.handler = { req, body ->
            when (req.url.encodedPath) {
                "/api/v1/config" -> FakeSyncServer.ok("""{"changed":false,"version":1,"latestSeq":{$seq}}""")
                "/api/v1/me/fcm-token" -> FakeSyncServer.ok("null")
                "/api/v1/sync/push" -> {
                    val items = AppJson.parseToJsonElement(body!!).jsonObject["changes"]!!.jsonArray.map { it.jsonObject }
                    FakeSyncServer.ok("""{"results":[${items.joinToString(",") { """{"entity":${it["entity"]},"uid":${it["uid"]},"status":"APPLIED"}""" }}]}""")
                }
                else -> FakeSyncServer.ok("""{"items":[],"nextAfter":5,"hasMore":false}""")
            }
        }
    }

    private suspend fun feedback(uid: String) {
        db.feedbackDao().insert(FeedbackEntity(uid = uid, category = "bug", content = "x", createdAt = 0, updatedAt = 0))
        db.outboxDao().enqueue(SyncEntity.FEEDBACK, uid, 1, now = 0)
    }

    @Test fun t25_thuTuBuoc_DonTruoc_LuuLastSyncAt() = runBlocking {
        feedback("f-treo"); db.outboxDao().markSyncing(listOf(db.outboxDao().find(SyncEntity.FEEDBACK, "f-treo")!!.localId), now = 0)
        feedback("f-loi"); db.outboxDao().markFailed(db.outboxDao().find(SyncEntity.FEEDBACK, "f-loi")!!.localId, ErrorCode.SERVER_ERROR, now = 0)
        keep.storage.putString(SecureStorage.KEY_PENDING_FCM_TOKEN, "tok")
        keep.storage.putString(SecureStorage.KEY_LAST_SYNC_ERROR, "RETRY")
        normalServer(SyncEntity.ORDER.joinToString(",") { "\"$it\":${if (it == SyncEntity.FEEDBACK) 9 else 0}" })

        assertEquals(SyncOutcome.OK, repo.runSync(now = 2 * day))

        assertEquals(listOf("GET /api/v1/config", "PUT /api/v1/me/fcm-token", "POST /api/v1/sync/push", "GET /api/v1/sync/pull"), server.paths())
        assertEquals("dòng SYNCING treo + FAILED lỗi tạm > 24 giờ đều được gửi", 0, db.outboxDao().countPending())
        assertEquals((2 * day).toString(), store(SecureStorage.KEY_LAST_SYNC_AT))
        assertNull(store(SecureStorage.KEY_LAST_SYNC_ERROR))
    }

    @Test fun t26_matMang_LuuLoi_KhongLuuLastSyncAt() = runBlocking {
        server.handler = { _, _ -> FakeSyncServer.offline() }

        assertEquals(SyncOutcome.RETRY, repo.runSync(now = day))

        assertNull(store(SecureStorage.KEY_LAST_SYNC_AT))
        assertEquals(ErrorCode.NETWORK, store(SecureStorage.KEY_LAST_SYNC_ERROR))
    }

    @Test fun t26b_biKhoa_Locked_DungSom() = runBlocking {
        feedback("f1")
        server.handler = { _, _ -> FakeSyncServer.error(403, ErrorCode.ACCOUNT_LOCKED) }

        assertEquals(SyncOutcome.LOCKED, repo.runSync(now = day))

        assertEquals("dừng sau config", listOf("GET /api/v1/config"), server.paths())
        assertEquals(ErrorCode.ACCOUNT_LOCKED, store(SecureStorage.KEY_LAST_SYNC_ERROR))
        assertTrue(db.feedbackDao().findByUid("f1") != null)
    }

    @Test fun t26c_pushConMucRetry_VanPull_LuuLastSyncAt_GhiLoi() = runBlocking {
        feedback("f1")
        server.handler = { req, _ ->
            when (req.url.encodedPath) {
                "/api/v1/config" -> FakeSyncServer.ok("""{"changed":false,"version":1,"latestSeq":{$seqAll5}}""")
                "/api/v1/sync/push" -> FakeSyncServer.ok("""{"results":[{"entity":"feedback","uid":"f1","status":"RETRY","errorCode":"PARENT_MISSING"}]}""")
                else -> FakeSyncServer.ok("""{"items":[],"nextAfter":5,"hasMore":false}""")
            }
        }

        assertEquals(SyncOutcome.RETRY, repo.runSync(now = day))

        assertTrue("pull vẫn chạy", server.paths().any { it.endsWith("/sync/pull") })
        assertEquals(day.toString(), store(SecureStorage.KEY_LAST_SYNC_AT))
        assertEquals(ErrorCode.SERVER_ERROR, store(SecureStorage.KEY_LAST_SYNC_ERROR))
    }

    @Test fun t23_pullBiNgat_KhongLuuLastSyncAt() = runBlocking {
        server.handler = { req, _ ->
            when (req.url.encodedPath) {
                "/api/v1/config" -> FakeSyncServer.ok("""{"changed":false,"version":1,"latestSeq":{$seqAll5}}""")
                else -> FakeSyncServer.offline()
            }
        }

        assertEquals(SyncOutcome.RETRY, repo.runSync(now = day))
        assertNull(store(SecureStorage.KEY_LAST_SYNC_AT))
    }

    @Test fun t27_khongCoGiMoi_Dung1Request() = runBlocking {
        SyncEntity.ORDER.forEach { keep.storage.putString(SecureStorage.KEY_PULL_CURSOR_PREFIX + it, "5") }
        keep.storage.putString(SecureStorage.KEY_LAST_SYNC_AT, "1")
        normalServer()

        assertEquals(SyncOutcome.OK, repo.runSync(now = 2))

        assertEquals(listOf("GET /api/v1/config"), server.paths())
    }
}
