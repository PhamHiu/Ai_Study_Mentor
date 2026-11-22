package com.aistudymentor.usecase.sync

import com.aistudymentor.data.repository.ISyncRepository
import com.aistudymentor.data.repository.sync.SyncStatus
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** A4-M1 — `GetSyncStatusUseCase` chỉ chuyển tiếp Flow của repository (A7). */
class GetSyncStatusUseCaseTest {
    @Test fun t04_chuyenTiepTrangThai() = runTest {
        val status = SyncStatus(isSyncing = true, pending = 3, failed = 1, lastSyncAt = 10L, lastError = "NETWORK")
        val repo = mockk<ISyncRepository> { every { observeStatus() } returns flowOf(status) }

        assertEquals(status, GetSyncStatusUseCase(repo)().first())
    }
}
