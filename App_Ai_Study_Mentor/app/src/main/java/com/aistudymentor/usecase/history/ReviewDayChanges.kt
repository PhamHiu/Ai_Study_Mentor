package com.aistudymentor.usecase.history

import com.aistudymentor.utils.DateUtils
import java.time.Clock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow

/** Nhãn ôn tập phải đổi qua 00:00 Việt Nam ngay cả khi tổng XP không đổi. */
internal fun reviewDayChanges(clock: Clock) = flow {
    while (true) {
        val now = clock.millis()
        val day = DateUtils.toVnDate(now)
        emit(day)
        val next = day.plusDays(1).atStartOfDay(DateUtils.VN_ZONE).toInstant().toEpochMilli()
        delay((next - now).coerceAtLeast(1))
    }
}
