package com.aistudymentor.usecase.feedback

import com.aistudymentor.data.repository.IFeedbackRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Gửi phản hồi: tiêu đề nối vào nội dung "tiêu đề: nội dung" (1 cột content, tách ở dấu ":" đầu tiên). */
class SendFeedbackUseCaseTest {
    private val repo = mockk<IFeedbackRepository> { coEvery { send(any(), any()) } returns AppResult.Success(1L) }
    private val useCase = SendFeedbackUseCase(repo)
    private val cat = AppConstants.FeedbackCategory.BUG

    @Test fun noiTieuDeVaNoiDung_catKhoangTrang() = runTest {
        assertTrue(useCase(cat, "  Lỗi đồng bộ ", "  Bấm không chạy: mất mạng  ") is AppResult.Success)
        coVerify { repo.send(cat, "Lỗi đồng bộ: Bấm không chạy: mất mạng") }   // nội dung được chứa ":", tách theo dấu đầu tiên
    }

    @Test fun tieuDeRongHoacCoDauHaiCham_baoLoi_khongGui() = runTest {
        assertEquals(SendFeedbackUseCase.TITLE_EMPTY, (useCase(cat, "  ", "abc") as AppResult.Error).message)
        assertEquals(SendFeedbackUseCase.TITLE_COLON, (useCase(cat, "A:B", "abc") as AppResult.Error).message)
        assertEquals(SendFeedbackUseCase.CONTENT_EMPTY, (useCase(cat, "Tiêu đề", " ") as AppResult.Error).message)
        coVerify(exactly = 0) { repo.send(any(), any()) }
    }

    @Test fun caChuoiVuotGioiHanServer_baoLoi() = runTest {
        val title = "t".repeat(AppConstants.Feedback.TITLE_MAX_LENGTH)
        val content = "c".repeat(AppConstants.Feedback.MAX_LENGTH)
        assertTrue(useCase(cat, title, content) is AppResult.Error)
        val fits = "c".repeat(AppConstants.Feedback.MAX_LENGTH - title.length - AppConstants.Feedback.TITLE_SEPARATOR.length)
        assertTrue(useCase(cat, title, fits) is AppResult.Success)
    }
}
