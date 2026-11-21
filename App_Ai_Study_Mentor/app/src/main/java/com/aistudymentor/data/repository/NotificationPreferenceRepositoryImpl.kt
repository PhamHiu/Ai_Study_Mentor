package com.aistudymentor.data.repository

import com.aistudymentor.utils.SecureStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Lưu 2 công tắc thông báo trong `SecureStorage`, khóa riêng theo `userUid`. */
@Singleton
class NotificationPreferenceRepositoryImpl @Inject constructor(
    private val storage: SecureStorage
) : INotificationPreferenceRepository {

    /** Bản đã đọc của từng user ⇒ đổi công tắc thì màn đang mở cập nhật ngay. */
    private val writes = kotlinx.coroutines.sync.Mutex()
    private val cache = MutableStateFlow<Map<String, NotificationPreferences>>(emptyMap())

    override fun observe(userUid: String): Flow<NotificationPreferences> =
        cache.onStart { ensureLoaded(userUid) }.map { it[userUid] ?: NotificationPreferences() }

    override suspend fun setGlobalEnabled(userUid: String, enabled: Boolean) {
        write(userUid, KEY_GLOBAL, enabled) { it.copy(globalEnabled = enabled) }
    }

    override suspend fun setReminderEnabled(userUid: String, enabled: Boolean) {
        write(userUid, KEY_REMINDER, enabled) { it.copy(reminderEnabled = enabled) }
    }

    private suspend fun ensureLoaded(userUid: String) {
        if (userUid in cache.value) return
        val loaded = withContext(Dispatchers.IO) {
            NotificationPreferences(
                globalEnabled = read(userUid, KEY_GLOBAL) ?: true,
                reminderEnabled = read(userUid, KEY_REMINDER) ?: true
            )
        }
        cache.update { if (userUid in it) it else it + (userUid to loaded) }
    }

    private suspend fun write(
        userUid: String,
        key: String,
        enabled: Boolean,
        change: (NotificationPreferences) -> NotificationPreferences
    ) = writes.withLock {
        ensureLoaded(userUid)
        val saved = withContext(Dispatchers.IO) { storage.putStringCommitted(keyOf(userUid, key), enabled.toString()) }
        check(saved) { "Không lưu được lựa chọn thông báo." }
        cache.update { it + (userUid to change(it[userUid] ?: NotificationPreferences())) }
    }

    private fun read(userUid: String, key: String): Boolean? =
        storage.getString(keyOf(userUid, key))?.toBooleanStrictOrNull()

    private fun keyOf(userUid: String, key: String) = "$key$userUid"

    private companion object {
        const val KEY_GLOBAL = "pref.notify.global."
        const val KEY_REMINDER = "pref.notify.reminder."
    }
}
