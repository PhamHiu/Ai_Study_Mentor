package com.aistudymentor.usecase.gamification

import com.aistudymentor.data.repository.IChatXpRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ObserveChatXpUseCaseTest {
    @Test fun newConversationDoesNotReadRepository() = runBlocking {
        val useCase = ObserveChatXpUseCase(object : IChatXpRepository {
            override fun observeMessageXp(conversationLocalId: Long): Flow<Map<String, Long>> =
                error("Hội thoại mới chưa có ID")
        })
        assertTrue(useCase(0).first().isEmpty())
        assertTrue(useCase(-1).first().isEmpty())
    }

    @Test fun readFailureClearsPreviousBadgeWithoutFailingChat() = runBlocking {
        val useCase = ObserveChatXpUseCase(object : IChatXpRepository {
            override fun observeMessageXp(conversationLocalId: Long) = flow {
                assertEquals(12L, conversationLocalId)
                emit(mapOf("answer" to 7L))
                throw IllegalStateException("Room unavailable")
            }
        })
        assertEquals(listOf(mapOf("answer" to 7L), emptyMap<String, Long>()), useCase(12).toList())
    }

    @Test fun cancellationIsNotConvertedToEmptySuccess() = runBlocking {
        val useCase = ObserveChatXpUseCase(object : IChatXpRepository {
            override fun observeMessageXp(conversationLocalId: Long) = flow<Map<String, Long>> {
                throw CancellationException("Đổi hội thoại")
            }
        })
        try {
            useCase(1).first()
            fail("Cancellation phải truyền ra ngoài")
        } catch (expected: CancellationException) {
            assertEquals("Đổi hội thoại", expected.message)
        }
    }
}
