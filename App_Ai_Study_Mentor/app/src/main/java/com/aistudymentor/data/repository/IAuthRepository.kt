package com.aistudymentor.data.repository

import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.Flow

/**
 * Đăng ký, đăng nhập, đăng xuất, quên mật khẩu qua Supabase Auth (06, Mục 5.1 — F01, F02, F43). Chủ: A.
 *
 * Lớp hiện thực THẬT: [AuthRepositoryImpl] (Supabase). Bản debug có thể thay bằng đăng nhập giả
 * (`src/debug/.../fakedata/`) khi `USE_FAKE_DATA=true` — code dùng interface này không phải sửa gì.
 *
 * KHÔNG tự xóa Room khi đăng xuất — việc đó thuộc luồng đồng bộ (06, Mục 8.3).
 * Giai đoạn sau thêm: 2FA TOTP (`verifyMfa`, `setMfaEnabled`).
 */
interface IAuthRepository {

    /** Theo dõi trạng thái phiên (phát ngay giá trị hiện tại). */
    fun observeSession(): Flow<AuthState>

    /** Đăng nhập email + mật khẩu. @return user đã đăng nhập. */
    suspend fun signIn(email: String, password: String): AppResult<AuthState.LoggedIn>

    /** Đăng ký tài khoản mới (Supabase gửi email xác nhận tùy cấu hình project). */
    suspend fun signUp(email: String, password: String): AppResult<Unit>

    /** Gửi email đặt lại mật khẩu. */
    suspend fun sendPasswordReset(email: String): AppResult<Unit>

    /** Đăng xuất khỏi Supabase (không xóa dữ liệu Room). */
    suspend fun signOut(): AppResult<Unit>
}
