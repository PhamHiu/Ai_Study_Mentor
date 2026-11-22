package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.ConversationSummaryEntity
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.usecase.history.ReviewConversationUseCase
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.DateUtils
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class HistoryRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: HistoryRepositoryImpl
    private val scheduled = AtomicInteger()
    private val now = Instant.parse("2026-11-16T05:00:00Z").toEpochMilli()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java).build()
        repository = HistoryRepositoryImpl(db, db.conversationDao(), db.outboxDao()) { scheduled.incrementAndGet() }
    }
    @After fun tearDown() { db.close() }

    @Test fun orderedHistoryCountsOnlyQuestionsAndMapsTime() = runBlocking {
        val older = conversation("Cũ", "MATH", now - 100)
        val first = conversation("Mới", "PHYSICS", now)
        val second = conversation("Cùng thời điểm", null, now)
        message(first, "user", "Câu 1")
        message(first, "user", "Câu 2")
        message(first, "ai", "Trả lời")
        db.conversationDao().upsertSummary(ConversationSummaryEntity(first, "Tóm tắt", now))
        val rows = repository.searchHistory().first()
        assertEquals(listOf(second, first, older), rows.map { it.localId })
        assertEquals(2L, rows[1].questionCount)
        assertEquals("Tóm tắt", rows[1].summary)
        assertEquals(DateUtils.toIso(now), rows[1].updatedAt)
        assertNull(rows[0].subject)
    }

    @Test fun searchEscapesWildcardsAndDoesNotDuplicateConversation() = runBlocking {
        val percent = conversation("Phần trăm", "MATH")
        val underscore = conversation("Gạch dưới", "ENGLISH")
        val slash = conversation("Đường dẫn", "MATH")
        message(percent, "user", "50% bài tập")
        message(percent, "ai", "50% đã giải")
        message(underscore, "user", "a_b")
        message(slash, "user", "C:\\study")
        assertEquals(listOf(percent), repository.searchHistory("%").first().map { it.localId })
        assertEquals(listOf(underscore), repository.searchHistory("_").first().map { it.localId })
        assertEquals(listOf(slash), repository.searchHistory("\\").first().map { it.localId })
        assertEquals(listOf(percent), repository.searchHistory("đã giải").first().map { it.localId })
        assertTrue(repository.searchHistory("' OR 1=1--").first().isEmpty())
        assertEquals(3, repository.searchHistory().first().size)
    }

    @Test fun filtersSubjectTogetherWithSearch() = runBlocking {
        val math = conversation("Toán", "MATH")
        val physics = conversation("Lý", "PHYSICS")
        message(math, "user", "công thức")
        message(physics, "user", "công thức")
        assertEquals(listOf(math), repository.searchHistory("công", "MATH").first().map { it.localId })
        assertEquals(2, repository.searchHistory("công", null).first().size)
        assertTrue(repository.searchHistory("không có", "MATH").first().isEmpty())
    }

    @Test fun subjectCountsRetainUnclassifiedAndIgnoreAiMessages() = runBlocking {
        val math = conversation("Toán", "MATH")
        val unknown = conversation("Chưa phân loại", null)
        message(math, "user", "a")
        message(math, "user", "b")
        message(math, "ai", "c")
        message(unknown, "user", "d")
        val rows = repository.observeSubjectCounts().first()
        assertEquals(listOf("MATH", null), rows.map { it.subject })
        assertEquals(listOf(2L, 1L), rows.map { it.questionCount })
    }

    @Test fun frequentTopicsRankByQuestionsAndRespectLimit() = runBlocking {
        val frequent = conversation("Ôn nhiều", "MATH", now - 100)
        val recent = conversation("Mới", "PHYSICS", now)
        conversation("Chưa có câu hỏi", null, now + 100)
        repeat(3) { message(frequent, "user", "câu $it") }
        message(recent, "user", "một câu")
        assertEquals(listOf(frequent), repository.observeFrequentTopics(1).first().map { it.localId })
        assertEquals(listOf(frequent, recent), repository.observeFrequentTopics(5).first().map { it.localId })
        assertEquals(0, db.outboxDao().countPending()) // gợi ý không tự cộng XP / ghi dữ liệu
    }

    @Test fun reviewMessagesHaveStableOrderAndDeletedConversationIsNull() = runBlocking {
        val id = conversation("Hội thoại", "MATH")
        val user = message(id, "user", "câu hỏi")
        val ai = message(id, "ai", "trả lời")
        assertEquals(listOf(user.uid, ai.uid), repository.observeMessages(id).first().map { it.uid })
        assertNotNull(repository.observeConversation(id).first())
        assertNull(repository.observeConversation(Long.MAX_VALUE).first())
    }

    @Test fun bookmarkPreservesMessageAndRequeuesLatestVersion() = runBlocking {
        val id = conversation("Hội thoại", "MATH")
        val ai = message(id, "ai", "**Lời giải**")
        assertEquals(true, (repository.toggleBookmark(ai.uid) as AppResult.Success).data)
        val updated = db.conversationDao().findMessageByUid(ai.uid)!!
        assertEquals(ai.content, updated.content)
        assertEquals(ai.createdAt, updated.createdAt)
        assertEquals(ai.conversationLocalId, updated.conversationLocalId)
        assertEquals(2, updated.rowVersion)
        assertEquals(listOf(ai.uid), repository.observeBookmarks().first().map { it.uid })
        assertEquals(false, (repository.toggleBookmark(ai.uid) as AppResult.Success).data)
        assertTrue(repository.observeBookmarks().first().isEmpty())
        // D2 (11 Mục 3.2): lần bật thứ 2 khi bản 2 chưa gửi ⇒ giữ version 2 (không lên 3)
        assertEquals(2, db.outboxDao().find("message", ai.uid)!!.queuedVersion)
        assertEquals(1, db.outboxDao().countPending())
        assertEquals(2, scheduled.get())
        assertEquals(1, db.conversationDao().getConversation(id)!!.rowVersion)
    }

    @Test fun bookmarkRejectsUserAndMissingMessageWithoutWriting() = runBlocking {
        val id = conversation("Hội thoại", null)
        val user = message(id, "user", "câu hỏi", bookmark = true)
        assertTrue(repository.observeBookmarks().first().isEmpty())
        assertEquals("VALIDATION_ERROR", (repository.toggleBookmark(user.uid) as AppResult.Error).code)
        assertEquals("NO_DATA", (repository.toggleBookmark("missing") as AppResult.Error).code)
        assertEquals(0, db.outboxDao().countPending())
        assertEquals(0, scheduled.get())
    }

    @Test fun outboxFailureRollsBackBookmark() = runBlocking {
        val ai = message(conversation("Hội thoại", null), "ai", "Lời giải")
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_bookmark BEFORE INSERT ON outbox WHEN NEW.entity = 'message' " +
                "BEGIN SELECT RAISE(ABORT, 'forced test failure'); END")
        assertTrue(repository.toggleBookmark(ai.uid) is AppResult.Error)
        assertEquals(ai, db.conversationDao().findMessageByUid(ai.uid))
        assertEquals(0, db.outboxDao().countPending())
        assertEquals(0, scheduled.get())
    }

    @Test fun schedulerFailureKeepsSavedBookmark() = runBlocking {
        val ai = message(conversation("Hội thoại", null), "ai", "Lời giải")
        val repo = HistoryRepositoryImpl(db, db.conversationDao(), db.outboxDao()) { error("not available") }
        assertTrue(repo.toggleBookmark(ai.uid) is AppResult.Success)
        assertTrue(db.conversationDao().findMessageByUid(ai.uid)!!.bookmark)
        assertEquals(1, db.outboxDao().countPending())
    }

    @Test fun bookmarkObserverReceivesCommittedChange() = runBlocking {
        val ai = message(conversation("Hội thoại", null), "ai", "Lời giải")
        withTimeout(5000) {
            val initial = CompletableDeferred<Unit>()
            val observer = async {
                repository.observeBookmarks().onEach { if (it.isEmpty()) initial.complete(Unit) }.first { it.isNotEmpty() }
            }
            initial.await()
            repository.toggleBookmark(ai.uid)
            assertEquals(ai.uid, observer.await().single().uid)
        }
    }

    @Test fun concurrentTogglesSerializeAndKeepOneOutboxRow() = runBlocking {
        val ai = message(conversation("Hội thoại", null), "ai", "Lời giải")
        coroutineScope {
            (1..10).map { async(Dispatchers.Default) { repository.toggleBookmark(ai.uid) } }.awaitAll()
                .forEach { assertTrue(it is AppResult.Success) }
        }
        val saved = db.conversationDao().findMessageByUid(ai.uid)!!
        assertFalse(saved.bookmark)
        // D2 (11 Mục 3.2): 10 lần sửa khi chưa gửi ⇒ chỉ 1 version mới (1 ⇒ 2), không lên 11
        assertEquals(2, saved.rowVersion)
        assertEquals(2, db.outboxDao().find("message", ai.uid)!!.queuedVersion)
        assertEquals(1, db.outboxDao().countPending())
    }

    @Test fun reviewAwardsRealRoomXpOnceUsingConversationUid() = runBlocking {
        val id = conversation("Hội thoại", "MATH")
        message(id, "user", "câu hỏi")
        message(id, "ai", "Lời giải")
        db.profileDao().insert(ProfileEntity(userUid = "test-user", email = "test@example.com", updatedAt = now))
        val xp = GamificationRepositoryImpl(db, db.gamificationDao(), db.profileDao(), db.configDao(),
            db.outboxDao(), Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC)) {}
        val review = ReviewConversationUseCase(repository, xp)
        assertEquals(2, (review(id) as AppResult.Success).data)
        assertEquals(0, (review(id) as AppResult.Success).data)
        val uid = db.conversationDao().getConversation(id)!!.uid
        assertTrue(xp.hasXpToday("review", uid))
        assertEquals(2L, db.profileDao().get()!!.totalXp)
        assertEquals(2, db.outboxDao().countPending()) // xp + profile
        assertEquals("NO_DATA", (review(Long.MAX_VALUE) as AppResult.Error).code)
    }

    private suspend fun conversation(title: String, subject: String?, at: Long = now): Long =
        db.conversationDao().insertConversation(ConversationEntity(title = title, subject = subject,
            createdAt = at, updatedAt = at))

    private suspend fun message(id: Long, sender: String, text: String, bookmark: Boolean = false): MessageEntity {
        val row = MessageEntity(conversationLocalId = id, sender = sender, content = text, bookmark = bookmark, createdAt = now)
        return row.copy(localId = db.conversationDao().insertMessage(row))
    }
}
