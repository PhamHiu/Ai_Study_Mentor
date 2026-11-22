package com.aistudymentor.usecase.sync

import com.aistudymentor.data.repository.ISyncRepository
import io.mockk.coEvery
import io.mockk.coVerifyOrder
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** A4-M2 — "Thử lại" (D6): đưa mục lỗi về hàng chờ RỒI mới hẹn đồng bộ. */
class RetrySyncUseCaseTest {
    @Test fun t07_retryFailedRoiRequestSync() = runTest {
        val repo = mockk<ISyncRepository>(relaxed = true)
        coEvery { repo.retryFailed() } returns 2

        RetrySyncUseCase(repo)()

        coVerifyOrder { repo.retryFailed(); repo.requestSync() }
    }
}
