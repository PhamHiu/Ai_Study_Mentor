package com.aistudymentor.ui.profile

import com.aistudymentor.data.repository.sync.SyncStatus
import com.aistudymentor.usecase.sync.GetSyncStatusUseCase
import com.aistudymentor.usecase.sync.RetrySyncUseCase
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** A4-M3 — `ProfileViewModel`: nghe trạng thái đồng bộ (D8) + "Thử lại" (D6). */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelSyncTest {
    private val dispatcher = StandardTestDispatcher()
    private val status = SyncStatus(isSyncing = false, pending = 1, failed = 2, lastSyncAt = 5L, lastError = null)
    private val retry = mockk<RetrySyncUseCase>(relaxed = true)

    private fun vm() = ProfileViewModel(
        logoutUseCase = mockk(relaxed = true),
        setNotificationPreference = mockk(relaxed = true),
        getProfile = mockk { every { this@mockk.invoke() } returns emptyFlow() },
        observeNotificationPreferences = mockk { every { this@mockk.invoke() } returns emptyFlow() },
        getEquippedAvatar = mockk { every { this@mockk.invoke() } returns emptyFlow() },
        getSyncStatus = mockk<GetSyncStatusUseCase> { every { this@mockk.invoke() } returns flowOf(status) },
        retrySync = retry
    )

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun t09b_ngheTrangThai() = runTest(dispatcher) {
        val model = vm()
        backgroundScope.launch { model.syncStatus.collect { } }
        advanceUntilIdle()
        assertEquals(status, model.syncStatus.value)
    }

    @Test fun t09c_bamThuLai_GoiRetrySyncUseCase() = runTest(dispatcher) {
        vm().retrySync()
        advanceUntilIdle()
        coVerify(exactly = 1) { retry() }
    }
}
