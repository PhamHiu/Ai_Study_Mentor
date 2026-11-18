package com.aistudymentor.di

import com.aistudymentor.data.repository.AccountRepositoryImpl
import com.aistudymentor.data.repository.AiRepositoryImpl
import com.aistudymentor.data.repository.ChatRepositoryImpl
import com.aistudymentor.data.repository.ConfigRepositoryImpl
import com.aistudymentor.data.repository.FeedbackRepositoryImpl
import com.aistudymentor.data.repository.GameRepositoryImpl
import com.aistudymentor.data.repository.IAiRepository
import com.aistudymentor.data.repository.IChatRepository
import com.aistudymentor.data.repository.IGameRepository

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
    @Binds abstract fun bindAiRepository(impl: AiRepositoryImpl): IAiRepository
    @Binds abstract fun bindChatRepository(impl: ChatRepositoryImpl): IChatRepository

    // ── C ──
    @Binds abstract fun bindGameRepository(impl: GameRepositoryImpl): IGameRepository


    // ── D ──
    @Binds abstract fun bindChatXpRepository(
        impl: com.aistudymentor.data.repository.GamificationRepositoryImpl
    ): com.aistudymentor.data.repository.IChatXpRepository
    @Binds abstract fun bindHistoryAttachmentRepository(
        impl: com.aistudymentor.data.repository.HistoryAttachmentRepositoryImpl
    ): com.aistudymentor.data.repository.IHistoryAttachmentRepository
    @Binds abstract fun bindProgressInsightRepository(
        impl: com.aistudymentor.data.repository.ProgressInsightRepositoryImpl
    ): com.aistudymentor.data.repository.IProgressInsightRepository
    @Binds abstract fun bindAnswerReviewRepository(
        impl: com.aistudymentor.data.repository.AnswerReviewRepositoryImpl
    ): com.aistudymentor.data.repository.IAnswerReviewRepository
    @Binds abstract fun bindAchievementRepository(
        impl: com.aistudymentor.data.repository.AchievementRepositoryImpl
    ): com.aistudymentor.data.repository.IAchievementRepository
    @Binds abstract fun bindRewardThemeRepository(
        impl: com.aistudymentor.data.repository.RewardThemeRepositoryImpl
    ): com.aistudymentor.data.repository.IRewardThemeRepository
    @Binds abstract fun bindRewardAvatarRepository(
        impl: com.aistudymentor.data.repository.GamificationRepositoryImpl
    ): com.aistudymentor.data.repository.IRewardAvatarRepository
    @Binds abstract fun bindHomeUsageRepository(
        impl: com.aistudymentor.data.repository.HomeUsageRepositoryImpl
    ): com.aistudymentor.data.repository.IHomeUsageRepository
    @Binds abstract fun bindProgressRepository(
        impl: com.aistudymentor.data.repository.ProgressRepositoryImpl
    ): com.aistudymentor.data.repository.IProgressRepository
    @Binds abstract fun bindHistoryRepository(
        impl: com.aistudymentor.data.repository.HistoryRepositoryImpl
    ): com.aistudymentor.data.repository.IHistoryRepository
    @Binds abstract fun bindGamificationRepository(
        impl: com.aistudymentor.data.repository.GamificationRepositoryImpl
    ): com.aistudymentor.data.repository.IGamificationRepository
}
