package com.aistudymentor.di

import com.aistudymentor.BuildConfig
import com.aistudymentor.data.repository.AuthRepositoryImpl
import com.aistudymentor.data.repository.IAuthRepository
import dagger.BindsOptionalOf
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.Optional
import javax.inject.Provider
import javax.inject.Qualifier
import javax.inject.Singleton

/**
 * Đánh dấu "đăng nhập thay thế chỉ có ở bản debug" (dữ liệu giả ở `src/debug/java/.../fakedata/`).
 * Bản release không có lớp nào gắn nhãn này.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DebugAuth

/**
 * Chọn lớp đăng nhập cho cả app — người dùng chỉ biết [IAuthRepository], không cần biết thật hay giả.
 *
 * - Mặc định: [AuthRepositoryImpl] — đăng nhập Supabase THẬT.
 * - Bản debug có `fakedata/` gắn [DebugAuth] VÀ `USE_FAKE_DATA=true` ⇒ dùng đăng nhập giả + dữ liệu mẫu.
 * - Bản release: không có `fakedata/`, `USE_FAKE_DATA` luôn `false` ⇒ luôn thật.
 *
 * Dùng `Provider` để chỉ tạo đúng 1 lớp được chọn (bản giả không tạo Supabase client).
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class AuthModule {

    /** Chỗ trống tùy chọn: bản debug có thể điền, bản release để trống. */
    @BindsOptionalOf
    @DebugAuth
    abstract fun debugAuthRepository(): IAuthRepository

    companion object {
        @Provides
        @Singleton
        fun provideAuthRepository(
            real: Provider<AuthRepositoryImpl>,
            @DebugAuth debug: Optional<Provider<IAuthRepository>>
        ): IAuthRepository =
            if (BuildConfig.USE_FAKE_DATA && debug.isPresent) debug.get().get() else real.get()
    }
}
