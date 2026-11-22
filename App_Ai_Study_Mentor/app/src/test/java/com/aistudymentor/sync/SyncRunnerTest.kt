package com.aistudymentor.sync

import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.repository.IChatRepository
import com.aistudymentor.data.repository.ISyncRepository
import com.aistudymentor.data.repository.sync.SyncOutcome
import com.aistudymentor.usecase.auth.LogoutResult
import com.aistudymentor.usecase.auth.LogoutUseCase
import com.aistudymentor.usecase.chat.CheckDuplicateQuestionUseCase
import com.aistudymentor.usecase.chat.GetAiAnswerUseCase
import com.aistudymentor.utils.AppConstants.ErrorCode
import com.aistudymentor.utils.AppResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** A3b-M2 — `SyncRunner` (thân `SyncWorker.doWork`, 11 Mục 2.5): hỏi AI (bước 3) ⇒ `runSync` ⇒ đổi `SyncOutcome`. */
class SyncRunnerTest {
    private val chat = mockk<IChatRepository>(relaxed = true)
    private val sync = mockk<ISyncRepository>()
    private val checkDuplicate = mockk<CheckDuplicateQuestionUseCase>()
    private val getAiAnswer = mockk<GetAiAnswerUseCase>()
    private val logout = mockk<LogoutUseCase>()
    private val runner = SyncRunner(chat, checkDuplicate, getAiAnswer, sync, logout)
    private val question = MessageEntity(localId = 7, conversationLocalId = 1, sender = "user", content = "1 + 1", createdAt = 0)

    @Before fun setUp() {
        coEvery { chat.getPendingUserMessages() } returns listOf(question)
        coEvery { chat.getConversation(1) } returns ConversationEntity(localId = 1, createdAt = 0, updatedAt = 0)
        coEvery { chat.countMessages(1) } returns 1
        coEvery { getAiAnswer(7, any(), any()) } returns AppResult.Success(question)
        coEvery { sync.runSync(any()) } returns SyncOutcome.OK
        coEvery { logout(true) } returns AppResult.Success(LogoutResult.Done)
    }

    @Test fun t31_hoiAiTruocRoiMoiDongBo() = runTest {
        assertEquals(SyncRunResult.SUCCESS, runner.run())

        coVerifyOrder {
            chat.resetStuckProcessingMessages()
            getAiAnswer(7, any(), any())
            sync.runSync(any())
        }
    }

    @Test fun t32_doiKetQua_RetryVaOk() = runTest {
        coEvery { sync.runSync(any()) } returns SyncOutcome.RETRY
        assertEquals(SyncRunResult.RETRY, runner.run())

        coEvery { sync.runSync(any()) } returns SyncOutcome.OK
        assertEquals(SyncRunResult.SUCCESS, runner.run())
    }

    @Test fun t33_hetPhienHoacBiKhoa_DangXuatGiuRoom_Success() = runTest {
        for (outcome in listOf(SyncOutcome.UNAUTHORIZED, SyncOutcome.LOCKED)) {
            coEvery { sync.runSync(any()) } returns outcome
            assertEquals(SyncRunResult.SUCCESS, runner.run())
        }
        coVerify(exactly = 2) { logout(true) }                              // force = true: không hỏi, GIỮ Room + Outbox
    }

    @Test fun t34_aiLoiMang_VanDongBo() = runTest {
        coEvery { getAiAnswer(7, any(), any()) } returns AppResult.Error(ErrorCode.NETWORK, "offline")
        coEvery { sync.runSync(any()) } returns SyncOutcome.RETRY

        assertEquals(SyncRunResult.RETRY, runner.run())
        coVerify(exactly = 1) { sync.runSync(any()) }
    }

    @Test fun t34b_chuaCoKhoaAi_GiuReceived_VanDongBo() = runTest {
        coEvery { getAiAnswer(7, any(), any()) } returns AppResult.Error(ErrorCode.AI_UNAVAILABLE, "chưa có khóa")

        assertEquals(SyncRunResult.SUCCESS, runner.run())
        coVerify(exactly = 1) { sync.runSync(any()) }
    }

    @Test fun push_chiTaiLen_khongHoiAi() = runTest {
        coEvery { sync.runPush(any()) } returns SyncOutcome.OK
        assertEquals(SyncRunResult.SUCCESS, runner.run(SyncMode.PUSH))
        coVerify(exactly = 1) { sync.runPush(any()) }
        coVerify(exactly = 0) { sync.runSync(any()); sync.runRestore(any()); chat.getPendingUserMessages() }
    }

    @Test fun restore_taiLaiToanBo_hetPhienThiDangXuat() = runTest {
        coEvery { sync.runRestore(any()) } returns SyncOutcome.UNAUTHORIZED
        assertEquals(SyncRunResult.SUCCESS, runner.run(SyncMode.RESTORE))
        coVerify(exactly = 0) { sync.runSync(any()); sync.runPush(any()) }
        coVerify(exactly = 1) { logout(true) }
    }
}
