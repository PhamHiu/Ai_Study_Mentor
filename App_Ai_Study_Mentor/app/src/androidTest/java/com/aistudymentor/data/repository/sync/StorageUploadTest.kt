package com.aistudymentor.data.repository.sync

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.FeedbackEntity
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.remote.integration.storage.AttachmentStorage
import com.aistudymentor.data.repository.SyncRepositoryImpl
import com.aistudymentor.utils.AppConstants.ErrorCode
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppConstants.SyncState
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.SecureStorage
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** A3b-M1 — D7b (11 Mục 2.5 bước 4, 3.8): upload tệp đính kèm lên Storage `<authUid>/<uid>.<đuôi>` TRƯỚC khi push tin nhắn. */
class StorageUploadTest {
    private lateinit var db: AppDatabase
    private lateinit var server: FakeSyncServer
    private lateinit var repo: SyncRepositoryImpl
    private lateinit var keep: SyncTestStorage
    private lateinit var file: File
    private val uploads = mutableListOf<Triple<String, Int, String>>()
    @Volatile private var uploadResult: AppResult<Unit> = AppResult.Success(Unit)

    private val storage = object : AttachmentStorage {
        override suspend fun upload(path: String, bytes: ByteArray, contentType: String): AppResult<Unit> {
            uploads += Triple(path, bytes.size, contentType); return uploadResult
        }
    }

    @Before fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        server = FakeSyncServer(); keep = SyncTestStorage(context)
        keep.storage.putString(SecureStorage.KEY_OWNER_UID, "auth-1")
        repo = SyncTestStorage.repository(context, db, server, keep.storage, storage)
        file = File(context.cacheDir, "anh-${System.nanoTime()}.jpg").apply { writeBytes(ByteArray(10) { 1 }) }
        server.handler = { _, body ->
            val items = AppJson.parseToJsonElement(body!!).jsonObject["changes"]!!.jsonArray.map { it.jsonObject }
            FakeSyncServer.ok("""{"results":[${items.joinToString(",") { """{"entity":${it["entity"]},"uid":${it["uid"]},"status":"APPLIED"}""" }}]}""")
        }
    }

    @After fun tearDown() { db.close(); keep.restore(); file.delete() }

    private suspend fun message(uid: String, imageUrl: String? = null, attachment: String? = file.absolutePath) {
        val convId = db.conversationDao().findConversationByUid("c1")?.localId
            ?: db.conversationDao().insertConversation(ConversationEntity(uid = "c1", createdAt = 0, updatedAt = 0))
        db.conversationDao().insertMessage(MessageEntity(uid = uid, conversationLocalId = convId, sender = "user", content = "Câu hỏi",
            requestId = "r-$uid", createdAt = 0, imageUrl = imageUrl, localAttachmentUri = attachment))
        db.outboxDao().enqueue(SyncEntity.MESSAGE, uid, 1, now = 0)
    }

    private fun sentImageUrl(uid: String) = server.bodies.flatMap { b -> AppJson.parseToJsonElement(b!!).jsonObject["changes"]!!.jsonArray.map { it.jsonObject } }
        .single { it["uid"]!!.jsonPrimitive.content == uid }["data"]!!.jsonObject["imageUrl"]?.jsonPrimitive?.content

    @Test fun t28_coTepChuaCoImageUrl_UploadTruoc_GuiKemDuongDan() = runBlocking {
        message("m1")

        assertEquals(SyncOutcome.OK, repo.pushOutbox())

        assertEquals(listOf(Triple("auth-1/m1.jpg", 10, "image/jpeg")), uploads)
        assertEquals("auth-1/m1.jpg", db.conversationDao().findMessageByUid("m1")!!.imageUrl)
        assertEquals("auth-1/m1.jpg", sentImageUrl("m1"))
        assertEquals("upload không phải bản sửa ⇒ không đổi version", 1, db.conversationDao().findMessageByUid("m1")!!.rowVersion)
    }

    @Test fun t29_uploadLoi_DongDoGiuPending_DongKhacVanGui() = runBlocking {
        message("m1")
        db.feedbackDao().insert(FeedbackEntity(uid = "f1", category = "bug", content = "x", createdAt = 0, updatedAt = 0))
        db.outboxDao().enqueue(SyncEntity.FEEDBACK, "f1", 1, now = 0)
        uploadResult = AppResult.Error(ErrorCode.NETWORK, "offline")

        assertEquals(SyncOutcome.RETRY, repo.pushOutbox())

        val r = db.outboxDao().find(SyncEntity.MESSAGE, "m1")!!
        assertEquals(SyncState.PENDING, r.status)
        assertTrue("tin nhắn thiếu ảnh không được gửi", server.bodies.none { it!!.contains("\"m1\"") })
        assertEquals(null, db.outboxDao().find(SyncEntity.FEEDBACK, "f1"))
    }

    @Test fun t30_daCoImageUrl_KhongUploadLai() = runBlocking {
        message("m1", imageUrl = "auth-1/m1.jpg")

        repo.pushOutbox()

        assertTrue(uploads.isEmpty())
        assertEquals("auth-1/m1.jpg", sentImageUrl("m1"))
    }

    @Test fun t30b_tepKhongConTrenMay_GuiKhongKemAnh() = runBlocking {
        message("m1", attachment = File(file.parentFile, "khong-co.jpg").absolutePath)

        assertEquals(SyncOutcome.OK, repo.pushOutbox())

        assertTrue(uploads.isEmpty())
        assertEquals(null, db.outboxDao().find(SyncEntity.MESSAGE, "m1"))
    }
}
