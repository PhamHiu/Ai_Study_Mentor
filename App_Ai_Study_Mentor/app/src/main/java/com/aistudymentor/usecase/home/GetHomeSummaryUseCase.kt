package com.aistudymentor.usecase.home

import com.aistudymentor.data.repository.IGamificationRepository
import com.aistudymentor.data.repository.IHistoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject

/** 06, Mục 5.2; 09, phần D: chỉ đọc hai Flow Room, dùng được khi tắt mạng. */
class GetHomeSummaryUseCase @Inject constructor(
    private val gamification: IGamificationRepository,
    private val history: IHistoryRepository
) {
    /** null khi chưa có profile; profile 0 XP và danh sách chủ đề rỗng vẫn là dữ liệu hợp lệ. */
    operator fun invoke(): Flow<HomeSummary?> = combine(
        gamification.observeXpStatus(),
        history.observeFrequentTopics(limit = 3)
    ) { xp, topics ->
        xp?.let { HomeSummary(it, topics) }
    }.distinctUntilChanged()
}
