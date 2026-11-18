package com.aistudymentor.usecase.history

import com.aistudymentor.data.repository.IGamificationRepository
import com.aistudymentor.data.repository.IHistoryRepository
import com.aistudymentor.utils.AppConstants
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf

/** Chỉ đọc ledger cho màn ôn, kể cả hội thoại chưa bookmark. null = chưa xác định, không hứa XP. */
class ObserveConversationReviewStatusUseCase internal constructor(
    private val history: IHistoryRepository,
    private val gamification: IGamificationRepository,
    private val days: () -> Flow<LocalDate>
) {
    @Inject constructor(history: IHistoryRepository, gamification: IGamificationRepository) :
        this(history, gamification, { reviewDayChanges(Clock.systemUTC()) })

    operator fun invoke(conversationLocalId: Long): Flow<Boolean?> {
        if (conversationLocalId <= 0) return flowOf(null)
        return combine(
            history.observeConversation(conversationLocalId), gamification.observeXpStatus(), days()
        ) { conversation, profile, _ ->
            if (conversation == null || profile == null) null
            else gamification.hasXpToday(AppConstants.XpSourceType.REVIEW, conversation.uid)
        }.distinctUntilChanged()
    }
}
