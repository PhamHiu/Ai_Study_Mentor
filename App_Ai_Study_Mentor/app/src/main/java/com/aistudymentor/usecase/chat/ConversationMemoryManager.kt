package com.aistudymentor.usecase.chat

import com.aistudymentor.data.local.dao.ConversationDao
import com.aistudymentor.data.local.entity.ConversationMemoryEntity
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.repository.ChatRepositoryImpl
import com.aistudymentor.data.repository.IAiRepository
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * AI2 — bộ nhớ hội thoại: tóm tắt DẦN các lượt đã trôi khỏi cửa sổ [WINDOW] tin gần nhất, lưu `conversation_memories`.
 * Chạy nền sau khi đã có câu trả lời, KHÔNG chặn người dùng, KHÔNG chạy mỗi lượt (chỉ khi có ≥ [MIN_NEW] tin cũ chưa gộp).
 * Lỗi AI2 chỉ bỏ qua (lần sau thử lại); câu trả lời chính không bị ảnh hưởng.
 */
@Singleton
class ConversationMemoryManager @Inject constructor(
    private val dao: ConversationDao,
    private val aiRepository: IAiRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

    fun onTurnCompleted(conversationLocalId: Long) {
        scope.launch { runCatching { update(conversationLocalId) } }
    }

    /** Ngữ cảnh gửi AI3 = bộ nhớ + cửa sổ gần nhất; `null` nếu hội thoại còn rất ngắn. */
    suspend fun buildContext(userMsg: MessageEntity, baseSummary: String?): String? {
        val all = visibleMessages(userMsg.conversationLocalId).filter { it.localId != userMsg.localId && it.createdAt < userMsg.createdAt }
        val window = all.takeLast(WINDOW)
        val memory = dao.getMemory(userMsg.conversationLocalId)?.memoryText?.takeIf { it.isNotBlank() }
        val parts = mutableListOf<String>()
        baseSummary?.takeIf { it.isNotBlank() }?.let { parts += it }
        memory?.let { parts += "[Bộ nhớ hội thoại]\n" + it.take(1200) }
        if (window.isNotEmpty()) parts += "[Các lượt gần nhất của CHÍNH hội thoại này]\n" + render(window, 240, 320)
        return parts.joinToString("\n\n").ifBlank { null }
    }

    private suspend fun update(conversationLocalId: Long): Unit = lock.withLock {
        val all = visibleMessages(conversationLocalId)
        if (all.size <= WINDOW) return@withLock
        val old = all.dropLast(WINDOW)
        val mem = dao.getMemory(conversationLocalId)
        val covered = mem?.coveredUntil ?: 0L
        val fresh = old.filter { it.createdAt > covered }
        if (fresh.size < MIN_NEW) return@withLock
        val res = aiRepository.summarizeMemory(mem?.memoryText, render(fresh, 400, 600))
        if (res !is AppResult.Success) return@withLock
        val until = fresh.last().createdAt
        val now = System.currentTimeMillis()
        if (mem == null) {
            dao.upsertMemory(ConversationMemoryEntity(conversationLocalId, res.data, 1, until, now))
        } else {
            dao.updateMemoryCas(conversationLocalId, res.data, until, now, mem.memoryVersion)
        }
    }

    private suspend fun visibleMessages(conversationLocalId: Long): List<MessageEntity> =
        dao.observeMessages(conversationLocalId).first().filterNot { ChatRepositoryImpl.isGuardMessage(it.content) }

    private fun render(list: List<MessageEntity>, userMax: Int, aiMax: Int): String = buildString {
        for (m in list) {
            if (m.sender == ChatRepositoryImpl.SENDER_USER) {
                if (m.content != ChatRepositoryImpl.ATTACHMENT_ONLY_QUESTION) appendLine("Học sinh: ${m.content.trim().take(userMax)}")
                else appendLine("Học sinh: (gửi kèm ảnh / tệp)")
            } else {
                val parsed = ChatRepositoryImpl.parseStructuredAiMessage(m.content)
                appendLine("Trợ lý: ${parsed.stepsMarkdown.trim().replace(Regex("\\s+"), " ").take(aiMax)}")
            }
        }
    }.trim()

    private companion object {
        const val WINDOW = 6
        const val MIN_NEW = 2
    }
}
