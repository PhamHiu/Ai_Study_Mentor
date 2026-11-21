package com.aistudymentor.usecase.history

import com.aistudymentor.data.remote.dto.history.HistoryItemDto
import com.aistudymentor.data.repository.IChatRepository
import com.aistudymentor.utils.AppResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bookmark ở trang Lịch sử: lưu / bỏ lưu cả hội thoại, dùng chung đường ghi với nút Lưu ở màn Chat. */
class ToggleConversationFavoriteUseCaseTest {

    private val chat = mockk<IChatRepository>()

    @Test fun delegatesToChatRepository(): Unit = runBlocking {
        coEvery { chat.toggleConversationFavorite(7) } returns AppResult.Success(true)
        assertEquals(AppResult.Success(true), ToggleConversationFavoriteUseCase(chat)(7))
        coVerify(exactly = 1) { chat.toggleConversationFavorite(7) }
    }

    @Test fun invalidConversationIsRejectedWithoutWriting(): Unit = runBlocking {
        assertTrue(ToggleConversationFavoriteUseCase(chat)(0) is AppResult.Error)
        coVerify(exactly = 0) { chat.toggleConversationFavorite(any()) }
    }

    @Test fun savedWhenFavoriteOrHasSavedAnswer() {
        fun item(favorite: Boolean, bookmark: Boolean) =
            HistoryItemDto(1, "u", "t", null, null, 1, "", "", 2, hasBookmark = bookmark, isFavorite = favorite)
        assertFalse(item(favorite = false, bookmark = false).isSaved)
        assertTrue(item(favorite = true, bookmark = false).isSaved)
        assertTrue(item(favorite = false, bookmark = true).isSaved)
    }
}
