package com.aistudymentor.di

import com.aistudymentor.data.repository.AccountRepositoryImpl
import com.aistudymentor.data.repository.ConfigRepositoryImpl
import com.aistudymentor.data.repository.FeedbackRepositoryImpl
import com.aistudymentor.data.repository.IAccountRepository
import com.aistudymentor.data.repository.IConfigRepository
import com.aistudymentor.data.repository.IFeedbackRepository
import com.aistudymentor.data.repository.ISyncRepository
import com.aistudymentor.data.repository.SyncRepositoryImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Nối interface Repository ⇄ lớp hiện thực (06, Mục 2.3 — chữ D của SOLID).
 * Mỗi Repository 1 dòng `@Binds`; giai đoạn Đồng bộ thêm `@Binds @IntoSet` cho 10 `ISyncHandler`.
 *
 * File dùng chung: mỗi người chỉ THÊM dòng vào khối của mình.
 * UseCase KHÔNG cần khai báo ở đây (Hilt tự tạo nhờ `@Inject constructor`).
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    // ── A ──
    @Binds abstract fun bindConfigRepository(impl: ConfigRepositoryImpl): IConfigRepository
    @Binds abstract fun bindAccountRepository(impl: AccountRepositoryImpl): IAccountRepository
    @Binds abstract fun bindFeedbackRepository(impl: FeedbackRepositoryImpl): IFeedbackRepository
    @Binds abstract fun bindSyncRepository(impl: SyncRepositoryImpl): ISyncRepository

    // ── B ──

    // ── C ──

    // ── D ──
}
