package com.aistudymentor.data.repository.sync

import android.content.Context
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.file.ProgressJsonStore
import com.aistudymentor.data.remote.integration.storage.AttachmentStorage
import com.aistudymentor.utils.AppResult
import com.aistudymentor.data.repository.SyncRepositoryImpl
import com.aistudymentor.sync.SyncScheduler
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.SecureStorage
import java.io.File

/**
 * `SecureStorage` dùng SharedPreferences THẬT của app ⇒ test lưu lại các khóa đồng bộ trước khi chạy và trả lại sau
 * (không làm hỏng `owner_uid`, con trỏ pull… của app trên máy ảo), đồng thời xóa chúng để test bắt đầu sạch.
 */
class SyncTestStorage(context: Context) {
    val storage = SecureStorage(context)
    private val keys = SyncEntity.ORDER.map { SecureStorage.KEY_PULL_CURSOR_PREFIX + it } +
        listOf(SecureStorage.KEY_LAST_SYNC_AT, SecureStorage.KEY_LAST_SYNC_ERROR, SecureStorage.KEY_PENDING_FCM_TOKEN, SecureStorage.KEY_OWNER_UID)
    private val saved = keys.associateWith { storage.getString(it) }

    init { keys.forEach { storage.remove(it) } }

    fun restore() = saved.forEach { (k, v) -> if (v == null) storage.remove(k) else storage.putString(k, v) }

    companion object {
        /** Storage giả: upload luôn thành công (test D7b truyền bản riêng). */
        val okStorage = object : AttachmentStorage {
            override suspend fun upload(path: String, bytes: ByteArray, contentType: String): AppResult<Unit> = AppResult.Success(Unit)
        }

        fun repository(context: Context, db: AppDatabase, server: FakeSyncServer, storage: SecureStorage,
                       attachments: AttachmentStorage = okStorage, scheduler: SyncScheduler = SyncScheduler(context)) = SyncRepositoryImpl(
            db = db, outboxDao = db.outboxDao(), profileDao = db.profileDao(), secureStorage = storage,
            accountApi = server.accountApi, configApi = server.configApi, syncApi = server.syncApi,
            handlers = setOf(ProfileSyncHandler(db), ConversationSyncHandler(db), MessageSyncHandler(db), GameSyncHandler(db),
                AttemptSyncHandler(db), XpSyncHandler(db), AiUsageSyncHandler(db), UserRewardSyncHandler(db),
                NotificationSyncHandler(db), FeedbackSyncHandler(db)),
            attachmentStorage = attachments,
            syncScheduler = scheduler,
            progressFiles = ProgressJsonStore(File(context.cacheDir, "sync-test-${System.nanoTime()}")),
            fcmTokenSource = { null }   // không hỏi Firebase thật — test chỉ dùng token chờ
        )
    }
}
