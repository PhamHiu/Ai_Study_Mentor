package com.aistudymentor.usecase.history

import com.aistudymentor.data.repository.IGamificationRepository
import com.aistudymentor.data.repository.IHistoryRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.DateUtils
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/** Chỉ đọc nhãn Bookmark từ ledger; xem danh sách không cộng XP hoặc ghi dữ liệu. */
class ObserveBookmarkReviewStatusUseCase internal constructor(
    private val history: IHistoryRepository,
    private val gamification: IGamificationRepository,
    private val days: () -> Flow<LocalDate>
) {
    @Inject constructor(history: IHistoryRepository, gamification: IGamificationRepository) :
        this(history, gamification, { vietnamDays(Clock.systemUTC()) })

    operator fun invoke(): Flow<Map<Long, Boolean>> = combine(
        history.observeBookmarks(), history.searchHistory(), gamification.observeXpStatus(), days()
    ) { bookmarks, conversations, profile, _ ->
        if (profile == null) emptyList() else {
            val ids = bookmarks.map { it.conversationLocalId }.toSet()
            conversations.filter { it.localId in ids }.distinctBy { it.localId }
        }
    }.map { conversations ->
        buildMap {
            for (conversation in conversations) {
                put(conversation.localId, gamification.hasXpToday(
                    AppConstants.XpSourceType.REVIEW, conversation.uid))
            }
        }
    }.distinctUntilChanged()

    companion object {
        // Ticker riêng: XP/level/streak có thể không đổi khi qua 00:00 nhưng nhãn ôn phải đổi.
        private fun vietnamDays(clock: Clock) = flow {
            while (true) {
                val now = clock.millis()
                val day = DateUtils.toVnDate(now)
                emit(day)
                val next = day.plusDays(1).atStartOfDay(DateUtils.VN_ZONE).toInstant().toEpochMilli()
                delay((next - now).coerceAtLeast(1))
            }
        }
    }
}
