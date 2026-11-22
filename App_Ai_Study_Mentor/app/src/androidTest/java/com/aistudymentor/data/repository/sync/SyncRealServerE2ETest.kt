package com.aistudymentor.data.repository.sync

import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.FeedbackEntity
import com.aistudymentor.data.repository.AuthRepositoryImpl
import com.aistudymentor.data.repository.IAccountRepository
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.data.repository.ISyncRepository
import com.aistudymentor.di.AuthModule
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.SecureStorage
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A3b test 39 — E2E THẬT (opt-in): app ⇔ server local (`10.0.2.2:5231`) ⇔ Supabase, bằng tài khoản thật.
 * Tài khoản đọc từ file tạm `/data/local/tmp/aism_e2e.json` (`{"email":…,"password":…}`) — KHÔNG ghi trong code; không có file ⇒ bỏ qua.
 * Dùng Room THẬT của app trên máy ảo. Không in tài khoản.
 *
 * 1. Đăng nhập ⇒ `loadAfterLogin` ⇒ `runSync` (khôi phục dữ liệu server) ⇒ OK.
 * 2. Ghi 1 phản hồi như lúc offline (Room + Outbox, 1 transaction) ⇒ `runSync` ⇒ dòng Outbox biến mất (server APPLIED).
 * 3. Giả máy mới cho loại `feedback`: xóa bản ở máy + con trỏ ⇒ `runSync` ⇒ phản hồi quay về từ server, đúng nội dung.
 */
@HiltAndroidTest
@UninstallModules(AuthModule::class)
class SyncRealServerE2ETest {
    @Module
    @InstallIn(SingletonComponent::class)
    object RealAuthModule {
        @Provides @Singleton
        fun auth(real: AuthRepositoryImpl): IAuthRepository = real
    }

    @get:Rule val hilt = HiltAndroidRule(this)
    @Inject lateinit var auth: IAuthRepository
    @Inject lateinit var sync: ISyncRepository
    @Inject lateinit var account: IAccountRepository
    @Inject lateinit var db: AppDatabase
    @Inject lateinit var storage: SecureStorage

    private val credsFile = File("/data/local/tmp/aism_e2e.json")

    @Before fun setUp() { hilt.inject() }

    @Test fun t39_ghiOffline_DongBo_LenServer_VaTaiVeLai() = runBlocking {
        assumeTrue("Chỉ chạy khi có file tài khoản tạm", credsFile.canRead())
        val creds = AppJson.parseToJsonElement(credsFile.readText()).jsonObject
        val login = auth.signIn(creds["email"]!!.jsonPrimitive.content, creds["password"]!!.jsonPrimitive.content)
        assertTrue("đăng nhập thật thất bại: ${(login as? AppResult.Error)?.code}", login is AppResult.Success)
        val session = (login as AppResult.Success).data
        sync.prepareForUser(session.userUid)
        account.ensureLocalProfile(session.userUid, session.email, session.displayName)

        val loaded = sync.loadAfterLogin()
        assertTrue("loadAfterLogin: ${(loaded as? AppResult.Error)?.code}", loaded is AppResult.Success)
        println("E2E_STEP1 runSync=" + sync.runSync() + " lastError=" + storage.getString(SecureStorage.KEY_LAST_SYNC_ERROR))

        // 2. Ghi như lúc offline rồi đồng bộ
        val uid = UUID.randomUUID().toString()
        val content = "[E2E A3b] kiểm tra đồng bộ $uid"
        val now = System.currentTimeMillis()
        db.withTransaction {
            db.feedbackDao().insert(FeedbackEntity(uid = uid, category = "suggestion", content = content, createdAt = now, updatedAt = now))
            db.outboxDao().enqueue(SyncEntity.FEEDBACK, uid, 1, now)
        }
        val pushed = sync.runSync()
        println("E2E_STEP2 runSync=$pushed lastError=" + storage.getString(SecureStorage.KEY_LAST_SYNC_ERROR) + " FEEDBACK_UID=$uid")
        assertNull("server đã nhận ⇒ không còn dòng Outbox", db.outboxDao().find(SyncEntity.FEEDBACK, uid))
        assertEquals(SyncOutcome.OK, pushed)

        // 3. Giả máy mới cho loại feedback ⇒ tải về lại từ server
        db.openHelper.writableDatabase.execSQL("DELETE FROM feedback WHERE uid = ?", arrayOf(uid))
        storage.remove(SecureStorage.KEY_PULL_CURSOR_PREFIX + SyncEntity.FEEDBACK)
        assertEquals(SyncOutcome.OK, sync.runSync())
        assertEquals("phản hồi quay về từ server", content, db.feedbackDao().findByUid(uid)?.content)
        println("E2E_STEP3 OK")
    }

    /** D7b thật: tin nhắn kèm ảnh ⇒ upload Supabase Storage `<authUid>/<uid>.jpg` ⇒ push kèm `imageUrl` ⇒ dọn bằng dấu xóa D5. */
    @Test fun t39b_tinNhanKemAnh_UploadStorageThat_RoiXoaD5(): Unit = runBlocking {
        assumeTrue("Chỉ chạy khi có file tài khoản tạm", credsFile.canRead())
        val creds = AppJson.parseToJsonElement(credsFile.readText()).jsonObject
        val session = (auth.signIn(creds["email"]!!.jsonPrimitive.content, creds["password"]!!.jsonPrimitive.content) as AppResult.Success).data
        sync.prepareForUser(session.userUid)

        val image = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "e2e-${UUID.randomUUID()}.jpg")
        android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888).compress(
            android.graphics.Bitmap.CompressFormat.JPEG, 80, image.outputStream())
        val now = System.currentTimeMillis()
        val conv = ConversationEntity(title = "[E2E A3b] upload ảnh", createdAt = now, updatedAt = now)
        val msgUid = UUID.randomUUID().toString()
        val convId = db.withTransaction {
            val id = db.conversationDao().insertConversation(conv)
            db.conversationDao().insertMessage(MessageEntity(uid = msgUid, conversationLocalId = id, sender = "user", content = "Ảnh kiểm thử",
                requestId = UUID.randomUUID().toString(), requestState = "COMPLETED", createdAt = now, localAttachmentUri = image.absolutePath))
            db.outboxDao().enqueue(SyncEntity.CONVERSATION, conv.uid, 1, now)
            db.outboxDao().enqueue(SyncEntity.MESSAGE, msgUid, 1, now)
            id
        }

        try {
            val pushed = sync.runSync()
            val saved = db.conversationDao().findMessageByUid(msgUid)!!
            println("E2E_UPLOAD runSync=$pushed lastError=" + storage.getString(SecureStorage.KEY_LAST_SYNC_ERROR) + " imageUrl=${saved.imageUrl} MSG_UID=$msgUid CONV_UID=${conv.uid}")
            assertEquals("${session.userUid}/$msgUid.jpg", saved.imageUrl)
            assertNull(db.outboxDao().find(SyncEntity.MESSAGE, msgUid))
        } finally {
            // Dọn (kể cả khi đỏ giữa chừng): xóa hội thoại theo D5 ⇒ server xóa mềm (chưa từng lên server thì server IGNORED)
            db.withTransaction {
                db.outboxDao().delete(SyncEntity.MESSAGE, msgUid)
                db.outboxDao().enqueue(SyncEntity.CONVERSATION, conv.uid, conv.rowVersion + 1 /* D5 */, System.currentTimeMillis())
                db.conversationDao().deleteConversation(convId)
            }
            println("E2E_CLEANUP runSync=" + sync.runSync())
            image.delete()
        }
        assertNull(db.outboxDao().find(SyncEntity.CONVERSATION, conv.uid))
    }

    /**
     * Dọn dữ liệu E2E còn sót trong Room THẬT trên máy ảo (lượt trước đỏ giữa chừng): hội thoại `[E2E A3b] …` ⇒ dấu xóa D5
     * (lên server hay chưa đều đúng), phản hồi `[E2E A3b] …` chưa gửi ⇒ bỏ khỏi Room + Outbox. Không cần mạng.
     */
    @Test fun t00_donDuLieuE2EConSot(): Unit = runBlocking {
        assumeTrue("Chỉ chạy khi có file tài khoản tạm", credsFile.canRead())
        val raw = db.openHelper.readableDatabase
        val convs = raw.query("SELECT local_id, uid, row_version FROM conversations WHERE title LIKE '[E2E A3b]%'").use { c ->
            generateSequence { if (c.moveToNext()) Triple(c.getLong(0), c.getString(1), c.getInt(2)) else null }.toList()
        }
        val feedbacks = raw.query("SELECT uid FROM feedback WHERE content LIKE '[E2E A3b]%'").use { c ->
            generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList()
        }
        db.withTransaction {
            for ((localId, uid, version) in convs) {
                db.conversationDao().getMessageUids(localId).forEach { db.outboxDao().delete(SyncEntity.MESSAGE, it) }
                db.outboxDao().enqueue(SyncEntity.CONVERSATION, uid, version + 1 /* D5 */, System.currentTimeMillis())
                db.conversationDao().deleteConversation(localId)
            }
            for (uid in feedbacks) {
                if (db.outboxDao().find(SyncEntity.FEEDBACK, uid) != null) {   // chưa lên server ⇒ bỏ hẳn
                    db.outboxDao().delete(SyncEntity.FEEDBACK, uid)
                    db.openHelper.writableDatabase.execSQL("DELETE FROM feedback WHERE uid = ?", arrayOf(uid))
                }
            }
        }
        println("E2E_SWEEP conversations=${convs.size} feedbackChuaGui=${feedbacks.count()}")
    }
}
