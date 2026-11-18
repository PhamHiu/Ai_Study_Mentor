package com.aistudymentor.usecase.home

import com.aistudymentor.data.repository.HomeUsage
import com.aistudymentor.data.repository.IHomeUsageRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class GetHomeUsageUseCaseTest {
    @Test fun beforeVietnamMidnightUsesPreviousLocalDay() = runBlocking {
        assertWindow("2026-11-16T16:59:59Z", "2026-11-15T17:00:00Z", "2026-11-16T17:00:00Z")
    }
    @Test fun vietnamMidnightStartsNewHalfOpenDay() = runBlocking {
        assertWindow("2026-11-16T17:00:00Z", "2026-11-16T17:00:00Z", "2026-11-17T17:00:00Z")
    }
    @Test fun readFailureIsNotAdvertisedAsZeroUsage() = runBlocking {
        val repository = object : IHomeUsageRepository {
            override fun observeUsage(fromMillis: Long, untilMillis: Long): Flow<HomeUsage> = flow {
                throw java.io.IOException("read failure")
            }
        }
        try {
            GetHomeUsageUseCase(repository, Clock.systemUTC())().first()
            fail("Must propagate failure")
        } catch (_: java.io.IOException) { }
    }
    private suspend fun assertWindow(now: String, start: String, end: String) {
        var observed: Pair<Long, Long>? = null
        val expected = HomeUsage(4, 30, 2, 10)
        val repository = object : IHomeUsageRepository {
            override fun observeUsage(fromMillis: Long, untilMillis: Long): Flow<HomeUsage> {
                observed = fromMillis to untilMillis
                return flowOf(expected)
            }
        }
        val useCase = GetHomeUsageUseCase(repository, Clock.fixed(Instant.parse(now), ZoneOffset.UTC))
        assertEquals(expected, useCase().first())
        assertEquals(Instant.parse(start).toEpochMilli() to Instant.parse(end).toEpochMilli(), observed)
    }
}
