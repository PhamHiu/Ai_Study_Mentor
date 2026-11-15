package com.aistudymentor.di

import com.aistudymentor.data.repository.AccountRepositoryImpl
import com.aistudymentor.data.repository.ConfigRepositoryImpl
import com.aistudymentor.data.repository.FeedbackRepositoryImpl
import com.aistudymentor.data.repository.GameRepositoryImpl
import com.aistudymentor.data.repository.IAiRepository
import com.aistudymentor.data.repository.IGameRepository
import com.aistudymentor.data.repository.IGamificationRepository
import com.aistudymentor.data.repository.temp.TempAiRepository
import com.aistudymentor.data.repository.temp.TempGamificationRepository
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
    @Binds abstract fun bindGameRepository(impl: GameRepositoryImpl): IGameRepository
    // TẠM (C): bản giả để làm Game khi B / D chưa xong. XÓA 2 dòng này khi B có AiRepositoryImpl, D có GamificationRepositoryImpl
    // (lúc đó B, D tự thêm @Binds của mình ở khối B, D) — rồi xóa thư mục data/repository/temp/.
    @Binds abstract fun bindTempAiRepository(impl: TempAiRepository): IAiRepository
    @Binds abstract fun bindTempGamificationRepository(impl: TempGamificationRepository): IGamificationRepository

    // ── D ──
}
