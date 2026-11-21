package com.aistudymentor.data.repository

/**
 * Trạng thái phiên đăng nhập — `IAuthRepository.observeSession()` phát ra (06, Mục 7.2).
 * Không phụ thuộc thư viện Supabase ⇒ UseCase / ViewModel / test dùng được mà không cần SDK.
 */
sealed interface AuthState {

    /** Đang khôi phục phiên đã lưu (lúc mở app) — chưa biết đăng nhập hay chưa. */
    data object Loading : AuthState

    /** Chưa đăng nhập, hoặc phiên hết hạn / đã đăng xuất. */
    data object LoggedOut : AuthState

    /**
     * Đã đăng nhập.
     * @param userUid id Supabase Auth — cũng là `users.user_uid` trong Room và `uid` khi đồng bộ `profile`.
     */
    data class LoggedIn(val userUid: String, val email: String, val displayName: String? = null) : AuthState
}
