package com.aistudymentor.di

import com.aistudymentor.data.repository.sync.ProfileSyncHandler
import com.aistudymentor.data.repository.sync.ConversationSyncHandler
import com.aistudymentor.data.repository.sync.MessageSyncHandler
import com.aistudymentor.data.repository.sync.GameSyncHandler
import com.aistudymentor.data.repository.sync.AttemptSyncHandler
import com.aistudymentor.data.repository.sync.XpSyncHandler
import com.aistudymentor.data.repository.sync.AiUsageSyncHandler
import com.aistudymentor.data.repository.sync.UserRewardSyncHandler
import com.aistudymentor.data.repository.sync.NotificationSyncHandler
import com.aistudymentor.data.repository.sync.FeedbackSyncHandler
import com.aistudymentor.data.repository.sync.ISyncHandler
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
import dagger.multibindings.IntoSet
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
    @Binds abstract fun bindCustomAvatarRepository(impl: com.aistudymentor.data.repository.CustomAvatarRepositoryImpl): com.aistudymentor.data.repository.ICustomAvatarRepository
    @Binds abstract fun bindSyncRepository(impl: SyncRepositoryImpl): ISyncRepository
    @Binds abstract fun bindNotificationRepository(impl: com.aistudymentor.data.repository.NotificationRepositoryImpl): com.aistudymentor.data.repository.INotificationRepository
    // 10 ISyncHandler (11 Mục 2.7) — thêm loại đồng bộ = thêm 1 dòng, SyncHandlerRegistrationTest kiểm đủ / không trùng
    @Binds @IntoSet abstract fun bindProfileSyncHandler(h: ProfileSyncHandler): ISyncHandler
    @Binds @IntoSet abstract fun bindConversationSyncHandler(h: ConversationSyncHandler): ISyncHandler
    @Binds @IntoSet abstract fun bindMessageSyncHandler(h: MessageSyncHandler): ISyncHandler
    @Binds @IntoSet abstract fun bindGameSyncHandler(h: GameSyncHandler): ISyncHandler
    @Binds @IntoSet abstract fun bindAttemptSyncHandler(h: AttemptSyncHandler): ISyncHandler
    @Binds @IntoSet abstract fun bindXpSyncHandler(h: XpSyncHandler): ISyncHandler
    @Binds @IntoSet abstract fun bindAiUsageSyncHandler(h: AiUsageSyncHandler): ISyncHandler
    @Binds @IntoSet abstract fun bindUserRewardSyncHandler(h: UserRewardSyncHandler): ISyncHandler
    @Binds @IntoSet abstract fun bindNotificationSyncHandler(h: NotificationSyncHandler): ISyncHandler
    @Binds @IntoSet abstract fun bindFeedbackSyncHandler(h: FeedbackSyncHandler): ISyncHandler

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
