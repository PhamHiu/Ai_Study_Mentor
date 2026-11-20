package com.aistudymentor.usecase.progress

import com.aistudymentor.data.repository.IProgressRepository
import com.aistudymentor.utils.DateUtils
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*

/** Tuần hiện tại (T2–CN), tháng hiện tại, hoặc toàn bộ lịch sử; tự đổi kỳ qua 00:00 VN. */
@OptIn(ExperimentalCoroutinesApi::class)
class GetProgressSummaryUseCase internal constructor(
    private val repository: IProgressRepository,
    private val clock: Clock
) {
    @Inject constructor(repository: IProgressRepository) : this(repository, Clock.systemUTC())

    operator fun invoke(period: ProgressPeriod): Flow<ProgressSummary> = flow {
        while (true) {
            val now = clock.millis()
            emit(window(period, now))
            val tomorrow = DateUtils.toVnDate(now).plusDays(1)
                .atStartOfDay(DateUtils.VN_ZONE).toInstant().toEpochMilli()
            delay((tomorrow - now).coerceAtLeast(1))
        }
    }.distinctUntilChanged().flatMapLatest { window ->
        repository.observeSummary(window.fromMillis, window.untilMillis)
            .map { ProgressSummary(period, window, it) }
    }

    internal fun window(period: ProgressPeriod, now: Long): ProgressWindow =
        ProgressWindow.forPeriod(period, now)
}
