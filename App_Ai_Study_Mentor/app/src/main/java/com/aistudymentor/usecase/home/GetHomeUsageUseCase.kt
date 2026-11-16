package com.aistudymentor.usecase.home

import com.aistudymentor.data.repository.IHomeUsageRepository
import com.aistudymentor.utils.DateUtils
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*

/** Hạn mức hôm nay theo giờ Việt Nam; đổi ngày khi Home vẫn đang mở. */
@OptIn(ExperimentalCoroutinesApi::class)
class GetHomeUsageUseCase internal constructor(
    private val repository: IHomeUsageRepository,
    private val clock: Clock
) {
    @Inject constructor(repository: IHomeUsageRepository) : this(repository, Clock.systemUTC())
    operator fun invoke() = flow {
        while (true) {
            val now = clock.millis()
            val date = DateUtils.toVnDate(now)
            val start = date.atStartOfDay(DateUtils.VN_ZONE).toInstant().toEpochMilli()
            val end = date.plusDays(1).atStartOfDay(DateUtils.VN_ZONE).toInstant().toEpochMilli()
            emit(start to end)
            delay((end - now).coerceAtLeast(1))
        }
    }.distinctUntilChanged().flatMapLatest { (start, end) -> repository.observeUsage(start, end) }
}
