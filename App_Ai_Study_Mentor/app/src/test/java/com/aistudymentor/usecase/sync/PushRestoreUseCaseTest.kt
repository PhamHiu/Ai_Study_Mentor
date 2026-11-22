package com.aistudymentor.usecase.sync

import com.aistudymentor.data.repository.ISyncRepository
import com.aistudymentor.utils.NetworkMonitor
import io.mockk.coEvery
import io.mockk.every
import io.mockk.coVerifyOrder
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Màn Đồng bộ: "Đồng bộ" = đưa mục lỗi về hàng chờ RỒI hẹn lượt tải lên · "Khôi phục" = hẹn lượt tải lại toàn bộ. */
class PushRestoreUseCaseTest {
    private val repo = mockk<ISyncRepository>(relaxed = true)
    private val network = mockk<NetworkMonitor> { every { isOnlineNow() } returns true }

    @Test fun push_retryFailedRoiRequestPush() = runTest {
        coEvery { repo.retryFailed() } returns 2
        assertTrue(PushToServerUseCase(repo, network)())
        coVerifyOrder { repo.retryFailed(); repo.requestPush() }
    }

    @Test fun restore_requestRestore() {
        every { network.isOnlineNow() } returns false
        assertFalse(RestoreFromServerUseCase(repo, network)())     // mất mạng ⇒ báo "chờ mạng" nhưng vẫn hẹn
        verify(exactly = 1) { repo.requestRestore() }
    }
}
