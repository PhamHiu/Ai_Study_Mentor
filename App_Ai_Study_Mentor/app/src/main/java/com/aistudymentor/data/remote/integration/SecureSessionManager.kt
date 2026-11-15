package com.aistudymentor.data.remote.integration

import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.SecureStorage
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.user.UserSession
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lưu phiên đăng nhập Supabase dạng MÃ HÓA bằng [SecureStorage] (khóa Android Keystore) — yêu cầu SDD D8;
 * 06, Mục 4 (`integration/SecureSessionManager.kt`), Mục 11.4.
 *
 * supabase-kt gọi 3 hàm này: lưu khi đăng nhập / làm mới token, đọc khi mở app, xóa khi đăng xuất.
 */
@Singleton
class SecureSessionManager @Inject constructor(
    private val secureStorage: SecureStorage
) : SessionManager {

    override suspend fun saveSession(session: UserSession) {
        secureStorage.putString(SecureStorage.KEY_SESSION, AppJson.encodeToString(UserSession.serializer(), session))
    }

    /**
     * Phiên đã lưu. Chưa có hoặc dữ liệu hỏng ⇒ NÉM lỗi — đúng hợp đồng của supabase-kt 3.x:
     * thư viện gọi qua `loadSessionOrNull()` (tự bắt lỗi) ⇒ coi như chưa đăng nhập.
     */
    override suspend fun loadSession(): UserSession {
        val json = secureStorage.getString(SecureStorage.KEY_SESSION) ?: throw IllegalStateException("Chưa có phiên đăng nhập")
        return AppJson.decodeFromString(UserSession.serializer(), json)
    }

    override suspend fun deleteSession() = secureStorage.remove(SecureStorage.KEY_SESSION)
}
