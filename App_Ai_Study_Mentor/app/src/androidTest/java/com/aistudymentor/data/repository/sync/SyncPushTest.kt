package com.aistudymentor.data.repository.sync

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.FeedbackEntity
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.repository.SyncRepositoryImpl
import com.aistudymentor.utils.AppConstants.ErrorCode
import com.aistudymentor.utils.AppConstants.Sync
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppConstants.SyncState
import com.aistudymentor.utils.AppJson
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A3a-M2 — `pushOutbox()`: lô ≤ 100, cha trước con, xử lý 4 kết quả + lỗi cả request (11 Mục 2.5, 2.6, 3.4, 3.7). */
class SyncPushTest {
    private lateinit var db: AppDatabase
    private lateinit var server: FakeSyncServer
    private lateinit var repo: SyncRepositoryImpl
    private lateinit var keep: SyncTestStorage
    private val t = 1_000_000L

    @Before fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        server = FakeSyncServer(); keep = SyncTestStorage(context)
        repo = SyncTestStorage.repository(context, db, server, keep.storage)
    }

    @After fun tearDown() { db.close(); keep.restore() }

    /** Server trả [status] cho mọi mục (theo đúng thứ tự gửi). */
    private fun replyAll(status: String, errorCode: String? = null) {
        server.handler = { _, body ->
            val items = AppJson.parseToJsonElement(body!!).jsonObject["changes"]!!.jsonArray.map { it.jsonObject }
            FakeSyncServer.ok("""{"results":[${items.joinToString(",") {
                """{"entity":${it["entity"]},"uid":${it["uid"]},"status":"$status"${errorCode?.let { e -> ""","errorCode":"$e"""" } ?: ""}}"""
            }}]}""")
        }
    }

    private fun sentChanges(i: Int = 0) = AppJson.parseToJsonElement(server.bodies[i]!!).jsonObject["changes"]!!.jsonArray.map { it.jsonObject }

    private suspend fun feedback(uid: String, at: Long = t) {
        db.feedbackDao().insert(FeedbackEntity(uid = uid, category = "bug", content = "Lỗi $uid", createdAt = at, updatedAt = at))
        db.outboxDao().enqueue(SyncEntity.FEEDBACK, uid, 1, now = at)
    }

    private suspend fun row(entity: String, uid: String) = db.outboxDao().find(entity, uid)

    @Test fun t06_guiChaTruocCon_DungQueuedVersion() = runBlocking {
        val convId = db.conversationDao().insertConversation(ConversationEntity(uid = "c1", createdAt = t, updatedAt = t, rowVersion = 3))
        db.conversationDao().insertMessage(MessageEntity(uid = "m1", conversationLocalId = convId, sender = "ai", content = "x", createdAt = t))
        db.outboxDao().enqueue(SyncEntity.MESSAGE, "m1", 1, now = t)            // tin nhắn xếp TRƯỚC
        db.outboxDao().enqueue(SyncEntity.CONVERSATION, "c1", 3, now = t + 5)
        replyAll("APPLIED")

        assertEquals(SyncOutcome.OK, repo.pushOutbox())

        val sent = sentChanges()
        assertEquals(listOf("c1", "m1"), sent.map { it["uid"]!!.jsonPrimitive.content })
        assertEquals(3, sent[0]["rowVersion"]!!.jsonPrimitive.int)
        assertEquals(0, db.outboxDao().countPending())
    }

    @Test fun t07_applied_XoaDong_SuaTiepTrongLucGui_GuiTiepBanMoiCungLuot() = runBlocking {
        feedback("f1"); feedback("f2")
        val reply = server.run { replyAll("IGNORED"); handler }
        var first = true
        server.handler = { req, body ->
            if (first) { first = false; runBlocking { db.outboxDao().enqueue(SyncEntity.FEEDBACK, "f2", 2, now = t + 1) } }  // sửa f2 khi đang gửi
            reply(req, body)
        }

        assertEquals(SyncOutcome.OK, repo.pushOutbox())

        assertEquals("lần 2 chỉ gửi bản mới của f2", listOf("f2" to 2), sentChanges(1).map { it["uid"]!!.jsonPrimitive.content to it["rowVersion"]!!.jsonPrimitive.int })
        assertEquals(0, db.outboxDao().countPending())
    }

    @Test fun t07b_ketQuaGhepTheoUid_KhongTheoViTri() = runBlocking {
        feedback("f1", at = t); feedback("f2", at = t + 1)
        server.handler = { _, _ ->   // server trả NGƯỢC thứ tự
            FakeSyncServer.ok("""{"results":[{"entity":"feedback","uid":"f2","status":"REJECTED","errorCode":"VALIDATION_ERROR"},{"entity":"feedback","uid":"f1","status":"APPLIED"}]}""")
        }

        repo.pushOutbox()

        assertNull(row(SyncEntity.FEEDBACK, "f1"))
        assertEquals(SyncState.FAILED, row(SyncEntity.FEEDBACK, "f2")!!.status)
    }

    @Test fun t08_retry_TangRetry_KhongLapVoHan() = runBlocking {
        feedback("f1")
        replyAll("RETRY", ErrorCode.PARENT_MISSING)

        assertEquals(SyncOutcome.RETRY, repo.pushOutbox())

        val r = row(SyncEntity.FEEDBACK, "f1")!!
        assertEquals(listOf<Any?>(SyncState.PENDING, 1, ErrorCode.PARENT_MISSING), listOf(r.status, r.retryCount, r.lastError))
        assertEquals("1 lượt chỉ gửi mục RETRY 1 lần", 1, server.requests.size)
    }

    @Test fun t09_rejected_Failed() = runBlocking {
        feedback("f1")
        replyAll("REJECTED", ErrorCode.VALIDATION)

        repo.pushOutbox()

        val r = row(SyncEntity.FEEDBACK, "f1")!!
        assertEquals(SyncState.FAILED to ErrorCode.VALIDATION, r.status to r.lastError)
    }

    @Test fun t10_daXoaOMay_GuiDauXoa_ChuaXoaDongTruocKhiServerTra() = runBlocking {
        db.outboxDao().enqueue(SyncEntity.CONVERSATION, "c-da-xoa", 4, now = t)    // Room không còn bản ghi (D5)
        var duringSend: String? = null
        server.handler = { _, _ ->
            duringSend = runBlocking { row(SyncEntity.CONVERSATION, "c-da-xoa")?.status }
            FakeSyncServer.ok("""{"results":[{"entity":"conversation","uid":"c-da-xoa","status":"APPLIED"}]}""")
        }

        repo.pushOutbox()

        val sent = sentChanges().single()
        assertTrue(sent["deleted"]!!.jsonPrimitive.boolean)
        assertEquals(4, sent["rowVersion"]!!.jsonPrimitive.int)
        assertEquals("{}", sent["data"].toString())
        assertEquals(SyncState.SYNCING, duringSend)
        assertNull(row(SyncEntity.CONVERSATION, "c-da-xoa"))
    }

    @Test fun t11_matMangHoac429_Pending_KhongTangRetry() = runBlocking {
        feedback("f1"); feedback("f2")
        server.handler = { _, _ -> FakeSyncServer.offline() }
        assertEquals(SyncOutcome.RETRY, repo.pushOutbox())

        server.handler = { _, _ -> FakeSyncServer.error(429) }
        assertEquals(SyncOutcome.RETRY, repo.pushOutbox())

        listOf("f1", "f2").forEach {
            val r = row(SyncEntity.FEEDBACK, it)!!
            assertEquals(listOf<Any?>(SyncState.PENDING, 0, ErrorCode.NETWORK), listOf(r.status, r.retryCount, r.lastError))
        }
    }

    @Test fun t11b_loiServer5xx_TangRetry() = runBlocking {
        feedback("f1")
        server.handler = { _, _ -> FakeSyncServer.error(500) }

        assertEquals(SyncOutcome.RETRY, repo.pushOutbox())

        assertEquals(1 to ErrorCode.SERVER_ERROR, row(SyncEntity.FEEDBACK, "f1")!!.let { it.retryCount to it.lastError })
    }

    @Test fun t12_hon100Dong_NhieuLo_DenKhiHet() = runBlocking {
        repeat(Sync.PUSH_BATCH + 30) { feedback("f$it", at = t + it) }
        replyAll("APPLIED")

        assertEquals(SyncOutcome.OK, repo.pushOutbox())

        assertEquals(listOf(Sync.PUSH_BATCH, 30), server.bodies.indices.map { sentChanges(it).size })
        assertEquals(0, db.outboxDao().countPending())
    }

    @Test fun t13_401_VePending_KhongGhiLoi_GiuRoom() = runBlocking {
        feedback("f1")
        server.handler = { _, _ -> FakeSyncServer.error(401) }

        assertEquals(SyncOutcome.UNAUTHORIZED, repo.pushOutbox())

        val r = row(SyncEntity.FEEDBACK, "f1")!!
        assertEquals(listOf<Any?>(SyncState.PENDING, null, 0), listOf(r.status, r.lastError, r.retryCount))
        assertTrue(db.feedbackDao().findByUid("f1") != null)
    }

    @Test fun t13b_403_BiKhoa_Locked() = runBlocking {
        feedback("f1")
        server.handler = { _, _ -> FakeSyncServer.error(403, ErrorCode.ACCOUNT_LOCKED) }

        assertEquals(SyncOutcome.LOCKED, repo.pushOutbox())
        assertEquals(SyncState.PENDING, row(SyncEntity.FEEDBACK, "f1")!!.status)
    }
}
