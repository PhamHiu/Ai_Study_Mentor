package com.aistudymentor.data.repository

import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.dao.OutboxDao
import com.aistudymentor.data.local.dao.ProfileDao
import androidx.room.withTransaction
import com.aistudymentor.data.local.entity.AppSettingEntity
import com.aistudymentor.data.local.entity.LevelRewardEntity
import com.aistudymentor.data.remote.api.AccountApi
import com.aistudymentor.data.remote.api.ConfigApi
import com.aistudymentor.data.remote.api.SyncApi
import com.aistudymentor.data.remote.integration.storage.AttachmentStorage
import com.aistudymentor.data.remote.integration.fcm.FcmTokenSource
import com.aistudymentor.data.local.entity.OutboxEntity
import com.aistudymentor.data.remote.dto.sync.SyncChangeDto
import com.aistudymentor.data.remote.dto.sync.SyncItemDto
import com.aistudymentor.data.remote.dto.sync.SyncPushRequestDto
import com.aistudymentor.data.repository.sync.ISyncHandler
import com.aistudymentor.data.repository.sync.SyncOutcome
import com.aistudymentor.data.repository.sync.SyncStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import com.aistudymentor.data.remote.dto.account.UpdateFcmTokenRequestDto
import com.aistudymentor.sync.SyncMode
import com.aistudymentor.sync.SyncScheduler
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.SecureStorage
import com.aistudymentor.utils.safeApiCall
import com.aistudymentor.utils.safeApiCallNoData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Xem [ISyncRepository]. */
@Singleton
class SyncRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
    private val outboxDao: OutboxDao,
    private val profileDao: ProfileDao,
    private val secureStorage: SecureStorage,
    private val accountApi: AccountApi,
    private val configApi: ConfigApi,
    private val syncApi: SyncApi,
    /** 10 handler — 1 / loại dữ liệu (`@IntoSet`, 11 Mục 2.7). */
    private val handlers: Set<@JvmSuppressWildcards ISyncHandler>,
    private val attachmentStorage: AttachmentStorage,
    private val syncScheduler: SyncScheduler,
    private val progressFiles: com.aistudymentor.data.local.file.ProgressJsonStore,
    private val fcmTokenSource: FcmTokenSource
) : ISyncRepository {

    /** Chặn 2 lần gọi chồng nhau (vd phiên phát lại khi xoay máy). */
    private val prepareMutex = Mutex()

    override suspend fun prepareForUser(userUid: String) = prepareMutex.withLock {
        // owner_uid chưa có (bản cũ chưa lưu) ⇒ coi chủ hồ sơ đang có trong Room là chủ dữ liệu
        val owner = secureStorage.getString(SecureStorage.KEY_OWNER_UID) ?: profileDao.get()?.userUid
        if (owner != null && owner != userUid) {
            // 11, Mục 3.3: xóa con trỏ pull TRƯỚC, clearAllTables() SAU
            AppConstants.SyncEntity.ORDER.forEach { secureStorage.remove(SecureStorage.KEY_PULL_CURSOR_PREFIX + it) }
            secureStorage.remove(SecureStorage.KEY_LAST_SYNC_AT)
            withContext(Dispatchers.IO) {
                db.clearAllTables()
                progressFiles.clearOwner(owner)
            }
        }
        if (owner != userUid) secureStorage.putString(SecureStorage.KEY_OWNER_UID, userUid)
    }

    override suspend fun pendingCount(): Int = outboxDao.countPending()

    override suspend fun sendPendingFcmToken(): AppResult<Unit> {
        // Không có token chờ (onNewToken chỉ chạy khi token mới sinh) ⇒ hỏi Firebase token hiện tại
        val token = secureStorage.getString(SecureStorage.KEY_PENDING_FCM_TOKEN)
            ?: fcmTokenSource.currentToken()
            ?: return AppResult.Success(Unit)
        val result = safeApiCallNoData { accountApi.updateFcmToken(UpdateFcmTokenRequestDto(token)) }
        if (result is AppResult.Success) secureStorage.remove(SecureStorage.KEY_PENDING_FCM_TOKEN)
        return result
    }

    override suspend fun refreshConfig(): AppResult<Map<String, Long>> {
        val current = db.configDao().get(AppConstants.ConfigKey.CONFIG_VERSION)?.settingValue?.toLongOrNull()
        val res = safeApiCall { configApi.getConfig(current) }
        if (res !is AppResult.Success) return res as AppResult.Error
        val cfg = res.data
        if (cfg.changed) {
            val now = System.currentTimeMillis()
            db.withTransaction {
                db.configDao().deleteAll()
                db.configDao().upsertAll(cfg.settings.orEmpty().map { (k, v) -> AppSettingEntity(k, v.toString(), now) } +
                    AppSettingEntity(AppConstants.ConfigKey.CONFIG_VERSION, cfg.version.toString(), now))
                // Danh mục reward: chỉ thêm / cập nhật, không xóa — user có thể đang giữ rewardId cũ (RewardCatalogTransactions)
                cfg.rewards?.let { list ->
                    db.gamificationDao().upsertLevelRewards(list.map {
                        LevelRewardEntity(it.rewardId, it.levelRequired, it.rewardName, it.description, it.rewardType, it.rewardValue)
                    })
                }
            }
        }
        return AppResult.Success(cfg.latestSeq)
    }

    /**
     * Bước 4 — push (11 Mục 2.5, 2.6, 3.4): lô ≤ 100 `PENDING` (cha trước con) ⇒ `SYNCING` ⇒ snapshot từ handler (không còn bản ghi ⇒
     * dấu xóa D5) ⇒ `POST /sync/push` ⇒ xử lý từng mục. Lặp tới khi hết `PENDING`; mục `RETRY` chỉ gửi 1 lần / lượt.
     */
    suspend fun pushOutbox(): SyncOutcome {
        val byEntity = handlers.associateBy { it.entity }
        val retried = mutableSetOf<Long>()                                   // RETRY / upload lỗi ⇒ để lượt sau
        while (true) {
            val candidates = outboxDao.getPendingBatch(AppConstants.Sync.PUSH_BATCH).filter { it.localId !in retried }
            if (candidates.isEmpty()) return if (retried.isEmpty()) SyncOutcome.OK else SyncOutcome.RETRY
            val (batch, uploadFailed) = candidates.partition { uploadAttachmentIfNeeded(it) }
            uploadFailed.forEach { retried += it.localId }
            if (batch.isEmpty()) continue
            outboxDao.markSyncing(batch.map { it.localId })
            val changes = batch.map { snapshot(it, byEntity[it.entity]) }
            val res = safeApiCall { syncApi.push(SyncPushRequestDto(changes)) }
            if (res is AppResult.Error) return failBatch(batch, res)
            val results = (res as AppResult.Success).data.results.associateBy { it.entity to it.uid }
            for (row in batch) {
                val result = results[row.entity to row.entityUid]
                when (result?.status) {
                    null -> { outboxDao.markRetry(row.localId, AppConstants.ErrorCode.SERVER_ERROR); retried += row.localId }  // server thiếu kết quả
                    AppConstants.PushStatus.APPLIED, AppConstants.PushStatus.IGNORED ->
                        outboxDao.deleteIfSent(row.localId, row.queuedVersion)     // 0 ⇒ user sửa tiếp khi đang gửi ⇒ đã về PENDING
                    AppConstants.PushStatus.RETRY -> {
                        outboxDao.markRetry(row.localId, result.errorCode ?: AppConstants.ErrorCode.SERVER_ERROR)
                        retried += row.localId
                        if (stepError == null) stepError = AppConstants.ErrorCode.SERVER_ERROR
                    }
                    else -> outboxDao.markFailed(row.localId, result.errorCode ?: AppConstants.ErrorCode.VALIDATION)
                }
            }
        }
    }

    override suspend fun loadAfterLogin(): AppResult<Unit> {
        stepError = null
        val latestSeq = when (val cfg = refreshConfig()) {
            is AppResult.Success -> cfg.data
            is AppResult.Error -> return cfg
        }
        return when (pullAll(latestSeq, entities = listOf(AppConstants.SyncEntity.PROFILE))) {
            SyncOutcome.OK -> AppResult.Success(Unit)
            SyncOutcome.LOCKED -> AppResult.Error(AppConstants.ErrorCode.ACCOUNT_LOCKED, "Tài khoản đã bị khóa")
            SyncOutcome.UNAUTHORIZED -> AppResult.Error(AppConstants.ErrorCode.UNAUTHORIZED, "Phiên đăng nhập đã hết hạn")
            SyncOutcome.RETRY -> AppResult.Error(stepError ?: AppConstants.ErrorCode.NETWORK, "Chưa tải được hồ sơ")
        }
    }

    /** Mã lỗi của bước gặp lỗi trong lượt đang chạy (D8). WorkManager unique work ⇒ mỗi lúc 1 lượt. */
    @Volatile private var stepError: String? = null

    override suspend fun runSync(now: Long): SyncOutcome {
        val latestSeq = when (val start = startRun(now)) {
            is AppResult.Success -> start.data
            is AppResult.Error -> return finish(outcomeOf(start))
        }
        val fullResync = needsFullResync(now)
        val push = pushOutbox()
        if (push == SyncOutcome.UNAUTHORIZED || push == SyncOutcome.LOCKED) return finish(push)
        val pull = pullAll(latestSeq, fullResync)
        if (pull == SyncOutcome.OK) secureStorage.putString(SecureStorage.KEY_LAST_SYNC_AT, now.toString())
        return finish(if (pull != SyncOutcome.OK) pull else push)
    }

    override suspend fun runPush(now: Long): SyncOutcome {
        val start = startRun(now)
        if (start is AppResult.Error) return finish(outcomeOf(start))
        return finish(pushOutbox())
    }

    override suspend fun runRestore(now: Long): SyncOutcome {
        val latestSeq = when (val start = startRun(now)) {
            is AppResult.Success -> start.data
            is AppResult.Error -> return finish(outcomeOf(start))
        }
        val pull = pullAll(latestSeq, fullResync = true)
        if (pull == SyncOutcome.OK) secureStorage.putString(SecureStorage.KEY_LAST_SYNC_AT, now.toString())
        return finish(pull)
    }

    /** Bước 0–2 chung của mọi lượt: dọn ⇒ `GET /config` ⇒ FCM. Lỗi ⇒ đã ghi [stepError], người gọi kết thúc lượt. */
    private suspend fun startRun(now: Long): AppResult<Map<String, Long>> {
        stepError = null
        outboxDao.resetSyncing(now)                                                   // bước 0: lượt trước chết giữa chừng
        outboxDao.resetStaleFailed(before = now - DAY_MS, now = now)                  // D6
        val cfg = refreshConfig()
        if (cfg is AppResult.Error) { stepError = cfg.code; return cfg }
        val fcm = sendPendingFcmToken()
        if (fcm is AppResult.Error && outcomeOf(fcm).let { it == SyncOutcome.UNAUTHORIZED || it == SyncOutcome.LOCKED }) {
            stepError = fcm.code; return fcm
        }
        return cfg
    }

    private fun finish(outcome: SyncOutcome): SyncOutcome {
        if (outcome == SyncOutcome.OK) secureStorage.remove(SecureStorage.KEY_LAST_SYNC_ERROR)
        else secureStorage.putString(SecureStorage.KEY_LAST_SYNC_ERROR, stepError ?: AppConstants.ErrorCode.SERVER_ERROR)
        return outcome
    }

    /**
     * D7b: tin nhắn có tệp (`local_attachment_uri`) mà chưa có `image_url` ⇒ upload `<authUid>/<uid>.<đuôi>` rồi lưu `image_url`
     * (không phải bản sửa của user ⇒ không đổi `row_version`, tin nhắn đang chờ gửi). Lỗi ⇒ `false`: giữ PENDING, không gửi tin thiếu ảnh.
     * Tệp không còn trên máy ⇒ gửi không kèm ảnh.
     */
    private suspend fun uploadAttachmentIfNeeded(row: OutboxEntity): Boolean {
        if (row.entity != AppConstants.SyncEntity.MESSAGE) return true
        val msg = db.conversationDao().findMessageByUid(row.entityUid) ?: return true
        if (msg.imageUrl != null) return true
        val file = msg.localAttachmentUri?.let { File(it) }?.takeIf { it.isFile } ?: return true
        val owner = secureStorage.getString(SecureStorage.KEY_OWNER_UID) ?: profileDao.get()?.userUid ?: return false
        val ext = file.extension.lowercase().ifBlank { "bin" }
        val path = "$owner/${msg.uid}.$ext"
        val bytes = withContext(Dispatchers.IO) { file.readBytes() }
        return when (val res = attachmentStorage.upload(path, bytes, mimeOf(ext))) {
            is AppResult.Success -> { db.conversationDao().updateMessage(msg.copy(imageUrl = path)); true }
            is AppResult.Error -> { if (stepError == null) stepError = res.code; false }
        }
    }

    private fun mimeOf(ext: String) = when (ext) {
        "jpg", "jpeg" -> "image/jpeg"; "png" -> "image/png"; "webp" -> "image/webp"; "pdf" -> "application/pdf"
        else -> "application/octet-stream"
    }

    /** Snapshot gửi lên; `rowVersion` = `queued_version` của dòng Outbox. Không còn bản ghi ⇒ dấu xóa `{deleted: true, data: {}}`. */
    private suspend fun snapshot(row: OutboxEntity, handler: ISyncHandler?): SyncChangeDto =
        handler?.loadChange(row.entityUid)?.copy(rowVersion = row.queuedVersion)
            ?: SyncChangeDto(row.entity, row.entityUid, row.queuedVersion, deleted = true, data = JsonObject(emptyMap()))

    /** Lỗi cả request: mất mạng / 429 ⇒ PENDING (không tăng retry) · 401 / 403 ⇒ PENDING không ghi lỗi (server chưa xử lý) · còn lại ⇒ thử lại. */
    private suspend fun failBatch(batch: List<OutboxEntity>, error: AppResult.Error): SyncOutcome {
        stepError = if (error.code in TRANSPORT_CODES) error.code else AppConstants.ErrorCode.SERVER_ERROR
        return when (error.code) {
            AppConstants.ErrorCode.NETWORK -> { batch.forEach { outboxDao.markPending(it.localId, AppConstants.ErrorCode.NETWORK) }; SyncOutcome.RETRY }
            AppConstants.ErrorCode.UNAUTHORIZED -> { outboxDao.resetSyncing(); SyncOutcome.UNAUTHORIZED }
            AppConstants.ErrorCode.ACCOUNT_LOCKED, AppConstants.ErrorCode.FORBIDDEN -> { outboxDao.resetSyncing(); SyncOutcome.LOCKED }
            else -> { batch.forEach { outboxDao.markRetry(it.localId, AppConstants.ErrorCode.SERVER_ERROR) }; SyncOutcome.RETRY }
        }
    }

    private val xpTransactions by lazy { GamificationTransactions(db, db.gamificationDao(), profileDao, db.configDao(), outboxDao) }

    /**
     * Bước 5 — pull (11 Mục 2.5, 3.1, 3.10): từng loại cha → con; bỏ qua loại có `latestSeq ≤ pull_cursor` (D9). Mỗi trang áp dụng
     * trong 1 transaction, commit xong mới lưu con trỏ. Handler trả `false` (chưa có cha) ⇒ dừng loại đó, không lưu con trỏ.
     * Sau trang `xp`: tính lại tổng XP + `xp_earned` (GHI NHỚ #13).
     */
    suspend fun pullAll(
        latestSeq: Map<String, Long>,
        fullResync: Boolean = false,
        /** Chỉ pull các loại này (giữ thứ tự cha → con của `ORDER`) — `loadAfterLogin` chỉ cần `profile`. */
        entities: Collection<String> = AppConstants.SyncEntity.ORDER
    ): SyncOutcome {
        val byEntity = handlers.associateBy { it.entity }
        // Tải lại toàn bộ (11 Mục 3.7): mọi con trỏ về 0, không bỏ qua loại nào, gom uid server để đối chiếu
        if (fullResync) AppConstants.SyncEntity.ORDER.forEach { secureStorage.remove(SecureStorage.KEY_PULL_CURSOR_PREFIX + it) }
        for (entity in AppConstants.SyncEntity.ORDER.filter { it in entities }) {
            val handler = byEntity[entity] ?: continue
            val key = SecureStorage.KEY_PULL_CURSOR_PREFIX + entity
            var cursor = secureStorage.getString(key)?.toLongOrNull() ?: 0L
            if (!fullResync && latestSeq[entity]?.let { it <= cursor } == true) continue
            val seen = mutableSetOf<String>()
            var pulledAll = false
            while (true) {
                val res = safeApiCall { syncApi.pull(entity, cursor) }
                if (res is AppResult.Error) { stepError = res.code; return outcomeOf(res) }
                val page = (res as AppResult.Success).data
                val complete = try {
                    db.withTransaction {
                        for (item in page.items) {
                            if (!handler.applyPulled(item, outboxDao.find(entity, item.uid) != null)) return@withTransaction false
                        }
                        if (entity == AppConstants.SyncEntity.XP) {
                            xpTransactions.recalculateFromLedger(System.currentTimeMillis())
                            db.attemptDao().refreshXpEarnedFromLedger()
                        }
                        true
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {                                  // dữ liệu lỗi ⇒ rollback cả trang, giữ con trỏ, lượt sau thử lại
                    stepError = AppConstants.ErrorCode.SERVER_ERROR
                    return SyncOutcome.RETRY
                }
                if (!complete) break                                      // chưa có cha ⇒ dừng loại này
                page.items.mapTo(seen) { it.uid }
                cursor = page.nextAfter
                secureStorage.putString(key, cursor.toString())
                if (!page.hasMore) { pulledAll = true; break }
            }
            if (fullResync && pulledAll) reconcile(entity, handler, seen)
        }
        return SyncOutcome.OK
    }

    /** Pull xong TRỌN 1 loại ⇒ xóa ở máy bản ghi server không trả và không còn dòng Outbox (đi qua đường xóa D5 của handler). */
    private suspend fun reconcile(entity: String, handler: ISyncHandler, serverUids: Set<String>) = db.withTransaction {
        for (uid in handler.localUids()) {
            if (uid in serverUids || outboxDao.find(entity, uid) != null) continue
            handler.applyPulled(SyncItemDto(uid = uid, rowVersion = 0, deleted = true, seq = 0, data = JsonObject(emptyMap())), false)
        }
    }

    /** `last_sync_at` cũ hơn `TOMBSTONE_DAYS`, hoặc chưa có mà đã có con trỏ pull ⇒ dấu xóa có thể đã bị server dọn ⇒ tải lại toàn bộ. */
    fun needsFullResync(now: Long): Boolean {
        val last = secureStorage.getString(SecureStorage.KEY_LAST_SYNC_AT)?.toLongOrNull()
            ?: return AppConstants.SyncEntity.ORDER.any { secureStorage.getString(SecureStorage.KEY_PULL_CURSOR_PREFIX + it) != null }
        return now - last > AppConstants.Sync.TOMBSTONE_DAYS * 24L * 60 * 60 * 1000
    }

    private fun outcomeOf(error: AppResult.Error): SyncOutcome = when (error.code) {
        AppConstants.ErrorCode.UNAUTHORIZED -> SyncOutcome.UNAUTHORIZED
        AppConstants.ErrorCode.ACCOUNT_LOCKED, AppConstants.ErrorCode.FORBIDDEN -> SyncOutcome.LOCKED
        else -> SyncOutcome.RETRY
    }

    override fun requestSync() = syncScheduler.enqueue(SyncMode.FULL, replacePending = true)

    override fun requestPush() = syncScheduler.enqueue(SyncMode.PUSH)

    override fun requestRestore() = syncScheduler.enqueue(SyncMode.RESTORE)

    override suspend fun retryFailed(): Int = outboxDao.retryFailed()

    // `last_sync_at` / `last_sync_error` (SecureStorage) không phát Flow ⇒ đọc lại mỗi khi Outbox hoặc WorkManager đổi
    // (lượt đồng bộ ghi 2 khóa này ngay trước khi Worker hết RUNNING ⇒ lần phát đó đã có giá trị mới).
    override fun observeStatus(): Flow<SyncStatus> =
        combine(outboxDao.observeCounts(), syncScheduler.observeRunning()) { counts, running ->
            SyncStatus(
                isSyncing = running,
                pending = counts.pending + counts.syncing,
                failed = counts.failed,
                lastSyncAt = secureStorage.getString(SecureStorage.KEY_LAST_SYNC_AT)?.toLongOrNull(),
                lastError = secureStorage.getString(SecureStorage.KEY_LAST_SYNC_ERROR)
            )
        }.distinctUntilChanged()

    private companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
        val TRANSPORT_CODES = setOf(AppConstants.ErrorCode.NETWORK, AppConstants.ErrorCode.UNAUTHORIZED,
            AppConstants.ErrorCode.ACCOUNT_LOCKED, AppConstants.ErrorCode.FORBIDDEN)
    }
}
