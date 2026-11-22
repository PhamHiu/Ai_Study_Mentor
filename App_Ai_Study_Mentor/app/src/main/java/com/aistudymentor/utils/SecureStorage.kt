package com.aistudymentor.utils

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Kho lưu chuỗi nhỏ được MÃ HÓA (06, Mục 11.5 — yêu cầu bảo mật SDD D8).
 *
 * Cách hoạt động:
 * - Khóa AES 256 bit nằm trong **Android Keystore** (phần cứng bảo vệ, app không đọc được khóa thô).
 * - Giá trị được mã hóa AES-GCM rồi lưu dạng Base64 trong SharedPreferences `secure_prefs`.
 *   Mỗi giá trị lưu = IV (12 byte) + dữ liệu mã hóa.
 *
 * Ai được dùng: `di/AppModule` (passphrase DB), Repository (session, owner_uid, con trỏ pull),
 * `integration/fcm` (token chờ gửi). UI và UseCase **không** dùng trực tiếp.
 *
 * Lưu ý: Keystore chỉ có trên Android ⇒ test lớp này bằng instrumented test (cổng G3).
 */
@Singleton
class SecureStorage @Inject constructor(@ApplicationContext context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Mã hóa [value] rồi lưu theo [key]. Ghi đè nếu key đã có. */
    fun putString(key: String, value: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, getOrCreateKey()) }
        val encrypted = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))   // IV đứng đầu để giải mã
        prefs.edit().putString(key, Base64.encodeToString(encrypted, Base64.NO_WRAP)).apply()
    }

    /**
     * D/F35: lưu preference và đợi ghi đĩa để báo lỗi chính xác trước khi đổi theme.
     * Caller Repository phải chạy trên Dispatchers.IO, không gọi từ UI/main thread.
     */
    fun putStringCommitted(key: String, value: String): Boolean {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, getOrCreateKey()) }
        val encrypted = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val previous = prefs.getString(key, null)
        fun restorePrevious() {
            val editor = prefs.edit()
            if (previous == null) editor.remove(key) else editor.putString(key, previous)
            editor.commit()
        }
        val committed = try {
            prefs.edit().putString(key, Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit()
        } catch (error: Exception) {
            restorePrevious()
            throw error
        }
        // SharedPreferences thay RAM trước khi ghi đĩa; trả lỗi thì khôi phục cả giá trị trong RAM.
        if (!committed) restorePrevious()
        return committed
    }

    /**
     * Đọc và giải mã giá trị theo [key].
     * @return chuỗi gốc, hoặc `null` nếu chưa có / không giải mã được (vd khóa Keystore bị xóa
     *   khi người dùng đổi khóa màn hình) — khi đó coi như chưa từng lưu.
     */
    fun getString(key: String): String? {
        val bytes = prefs.getString(key, null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return null
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, bytes, 0, IV_SIZE))
            }
            String(cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE), Charsets.UTF_8)
        }.getOrNull()
    }

    /** Xóa giá trị của [key]. */
    fun remove(key: String) = prefs.edit().remove(key).apply()

    /**
     * Passphrase mở database SQLCipher (06, Mục 6.3).
     * Lần đầu: sinh ngẫu nhiên 32 byte và lưu mã hóa. Các lần sau: trả lại đúng giá trị cũ
     * (mất passphrase = không mở được DB cũ).
     */
    fun getOrCreateDbPassphrase(): ByteArray {
        getString(KEY_DB_PASSPHRASE)?.let { return Base64.decode(it, Base64.NO_WRAP) }
        val random = ByteArray(32).also { SecureRandom().nextBytes(it) }
        putString(KEY_DB_PASSPHRASE, Base64.encodeToString(random, Base64.NO_WRAP))
        return random
    }

    /** Lấy khóa AES trong Android Keystore; chưa có thì tạo mới. */
    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).apply {
            init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
        }.generateKey()
    }

    companion object {
        private const val PREFS_NAME = "secure_prefs"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_ALIAS = "ai_study_mentor_key"
        private const val IV_SIZE = 12          // byte — độ dài IV chuẩn của GCM
        private const val GCM_TAG_BITS = 128
        private const val KEY_DB_PASSPHRASE = "db_passphrase"

        // ── Tên khóa dùng chung (06, Mục 11.5) ──
        /** Session Supabase (SecureSessionManager — giai đoạn Đăng nhập). */
        const val KEY_SESSION = "supabase_session"
        /** FCM token chờ gửi lên server (giai đoạn Thông báo). */
        const val KEY_PENDING_FCM_TOKEN = "pending_fcm_token"
        /** User đang sở hữu dữ liệu trong Room (06, Mục 8.3). */
        const val KEY_OWNER_UID = "owner_uid"
        /** Tiền tố con trỏ pull: + AppConstants.SyncEntity.* (giai đoạn Đồng bộ). */
        const val KEY_PULL_CURSOR_PREFIX = "pull_cursor."
        /** Thời điểm đồng bộ gần nhất — "Đã đồng bộ lúc …" trên Home. */
        const val KEY_LAST_SYNC_AT = "last_sync_at"
        /** Mã lỗi của lượt đồng bộ gần nhất (D8 — 11 Mục 3.9); lượt thành công ⇒ xóa. */
        const val KEY_LAST_SYNC_ERROR = "last_sync_error"
    }
}
