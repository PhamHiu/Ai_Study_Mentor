package com.aistudymentor.ui.profile

import com.aistudymentor.data.repository.sync.SyncStatus
import com.aistudymentor.usecase.sync.GetSyncStatusUseCase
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

/** A4-M3 — `ProfileViewModel`: nghe trạng thái đồng bộ (D8). Nút Đồng bộ / Khôi phục nằm ở màn Đồng bộ. */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelSyncTest {
    private val dispatcher = StandardTestDispatcher()
    private val status = SyncStatus(isSyncing = false, pending = 1, failed = 2, lastSyncAt = 5L, lastError = null)

    private fun vm() = ProfileViewModel(
        logoutUseCase = mockk(relaxed = true),
        setNotificationPreference = mockk(relaxed = true),
        getProfile = mockk { every { this@mockk.invoke() } returns emptyFlow() },
        observeNotificationPreferences = mockk { every { this@mockk.invoke() } returns emptyFlow() },
        observeAvatarImage = mockk { every { this@mockk.invoke() } returns emptyFlow() },
        setCustomAvatar = mockk(relaxed = true),
        resetAvatar = mockk(relaxed = true),
        getSyncStatus = mockk<GetSyncStatusUseCase> { every { this@mockk.invoke() } returns flowOf(status) }
    )

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun t09b_ngheTrangThai() = runTest(dispatcher) {
        val model = vm()
        backgroundScope.launch { model.syncStatus.collect { } }
        advanceUntilIdle()
        assertEquals(status, model.syncStatus.value)
    }
}
