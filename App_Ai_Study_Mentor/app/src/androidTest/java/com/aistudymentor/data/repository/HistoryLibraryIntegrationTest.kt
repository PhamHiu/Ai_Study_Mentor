package com.aistudymentor.data.repository

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.ConversationSummaryEntity
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.ui.history.HistoryScreen
import com.aistudymentor.ui.history.HistoryTab
import com.aistudymentor.ui.history.HistoryViewModel
import com.aistudymentor.usecase.history.GetBookmarksUseCase
import com.aistudymentor.usecase.history.GetHistoryLibraryUseCase
import com.aistudymentor.usecase.history.ObserveBookmarkReviewStatusUseCase
import com.aistudymentor.usecase.history.SearchHistoryUseCase
import com.aistudymentor.usecase.history.ToggleBookmarkUseCase
import com.aistudymentor.usecase.history.ToggleConversationFavoriteUseCase
import java.time.Clock
import com.aistudymentor.utils.ConversationTopic
import com.aistudymentor.utils.UiState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Room riêng trong bộ nhớ, không nạp hoặc sửa dữ liệu demo trên điện thoại. */
class HistoryLibraryIntegrationTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: HistoryRepositoryImpl
    private val now = 1794801600000L

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java).build()
        repository = HistoryRepositoryImpl(db, db.conversationDao(), db.outboxDao()) { error("Chỉ đọc, không hẹn sync") }
    }
    @After fun tearDown() { db.close() }

    @Test fun libraryKeepsAllSchoolCodesFreeformSubjectsAndUnknownGroup() = runBlocking {
        listOf("MATH", "CIVICS", "INFORMATICS", "TECHNOLOGY", "OTHER", "Kinh tế lượng", null, "")
            .forEachIndexed { i, s -> conversation("Chủ đề $i", s) }
        val library = GetHistoryLibraryUseCase(repository)().first()
        assertEquals(8, library.items.size)
        assertEquals(listOf("MATH", "CIVICS", "INFORMATICS", "TECHNOLOGY", "OTHER", "Kinh tế lượng", ""),
            library.subjects.map { it.key })
        assertEquals(2, library.subjects.last().conversationCount)
        assertEquals(8, library.subjects.sumOf { it.conversationCount })
        assertEquals(0, db.outboxDao().countPending())
    }

    @Test fun summaryIsCleanInHistoryHomeAndReviewWithoutChangingStoredMetadata() = runBlocking {
        val id = conversation("Định luật Newton", "PHYSICS")
        message(id, "user", "Đề bài")
        val body = "Đề bài: tính lực\nF = ma."
        val raw = ConversationTopic.withTitleLock(
            ChatRepositoryImpl.packSummaryWithVector(body, "tính lực Newton"), true)
        db.conversationDao().upsertSummary(ConversationSummaryEntity(id, raw, now))
        assertEquals(body, repository.searchHistory().first().single().summary)
        assertEquals(body, repository.observeConversation(id).first()!!.summary)
        assertEquals(body, repository.observeFrequentTopics(3).first().single().summary)
        assertEquals(raw, db.conversationDao().getSummary(id)!!.summary)
        assertTrue(ConversationTopic.isTitleLocked(raw))
        assertNotNull(ChatRepositoryImpl.unpackEmbeddedVector(raw))
        assertEquals(body, ChatRepositoryImpl.unpackSummaryText(raw))
        assertEquals(0, db.outboxDao().countPending())
    }

    @Test fun searchFindsRenamedTitleAndStillEscapesSqlWildcards() = runBlocking {
        val id = conversation("Ôn 50% — Tin_học", "INFORMATICS")
        message(id, "user", "Nội dung không giống tên")
        conversation("Tên khác", "MATH")
        assertEquals(id, repository.searchHistory("Tin_học").first().single().localId)
        assertEquals(id, repository.searchHistory("%").first().single().localId)
        assertEquals(id, repository.searchHistory("_", "INFORMATICS").first().single().localId)
        assertTrue(repository.searchHistory("Tin_học", "MATH").first().isEmpty())
        assertTrue(repository.searchHistory("' OR 1=1--").first().isEmpty())
    }

    @Test fun bookmarkFlagAndMessageCountReactToActualAiMessages() = runBlocking {
        val id = conversation("Hội thoại", "TECHNOLOGY")
        message(id, "user", "Câu hỏi", bookmarked = true) // không được coi là bookmark AI
        val ai = message(id, "ai", "Lời giải", bookmarked = false)
        val initial = repository.searchHistory().first().single()
        assertEquals(1L, initial.questionCount)
        assertEquals(2L, initial.messageCount)
        assertFalse(initial.hasBookmark)
        withTimeout(5000) {
            val ready = CompletableDeferred<Unit>()
            val changed = async {
                repository.searchHistory().onEach { ready.complete(Unit) }.first { it.single().hasBookmark }
            }
            ready.await()
            db.conversationDao().updateMessage(ai.copy(bookmark = true))
            assertTrue(changed.await().single().hasBookmark)
        }
        message(id, "ai", "Giải thích thêm")
        val latest = repository.observeConversation(id).first()!!
        assertEquals(3L, latest.messageCount)
        assertEquals(1L, latest.questionCount)
        assertTrue(latest.hasBookmark)
    }

    @Test fun tabsAndSubjectSelectionUseRoomAndSurviveViewModelRecreation() = runBlocking {
        val math = conversation("Phương trình", "MATH")
        message(math, "ai", "Nghiệm", bookmarked = true)
        val specialty = conversation("Kinh tế lượng", "Kinh tế lượng")
        message(specialty, "user", "OLS")
        val unknown = conversation("Chưa phân loại", null)
        message(unknown, "user", "Câu hỏi")
        var vm = createViewModel(SavedStateHandle())
        var collector = launch { vm.uiState.collect() }
        try {
            assertEquals(3, awaitScreen(vm) { it.totalCount == 3 }.rows.size)
            withContext(Dispatchers.Main) { vm.setTab(HistoryTab.BOOKMARKS) }
            assertEquals(listOf(math), awaitScreen(vm) { it.tab == HistoryTab.BOOKMARKS }.rows.map { it.localId })
            withContext(Dispatchers.Main) { vm.setTab(HistoryTab.SUBJECTS) }
            assertEquals(3, awaitScreen(vm) { it.tab == HistoryTab.SUBJECTS }.visibleSubjects.size)
            withContext(Dispatchers.Main) { vm.openSubject("Kinh tế lượng"); vm.setQuery(" OLS ") }
            assertEquals(listOf(specialty), awaitScreen(vm) {
                it.selectedSubject == "Kinh tế lượng" && it.tab == HistoryTab.ALL &&
                    it.rows.map { row -> row.localId } == listOf(specialty)
            }.rows.map { it.localId })
            collector.cancelAndJoin()
            withContext(Dispatchers.Main) { vm.viewModelScope.cancel() }
            vm = createViewModel(SavedStateHandle(mapOf("history_query" to " OLS ",
                "history_subject" to "Kinh tế lượng", "history_tab" to HistoryTab.ALL.name)))
            collector = launch { vm.uiState.collect() }
            assertEquals(specialty, awaitScreen(vm) { it.rows.size == 1 }.rows.single().localId)
            withContext(Dispatchers.Main) { vm.setQuery(""); vm.setSubject("") }
            assertEquals(unknown, awaitScreen(vm) { it.selectedSubject == "" && it.rows.size == 1 }.rows.single().localId)
        } finally {
            collector.cancelAndJoin()
            withContext(Dispatchers.Main) { vm.viewModelScope.cancel() }
        }
    }

    @Test fun emptySearchKeepsSubjectCatalogueAndBookmarkChangesRefreshTab(): Unit = runBlocking {
        val id = conversation("Tin học", "INFORMATICS")
        val ai = message(id, "ai", "Thuật toán")
        val vm = createViewModel(SavedStateHandle())
        val collector = launch { vm.uiState.collect() }
        try {
            awaitScreen(vm) { it.totalCount == 1 }
            withContext(Dispatchers.Main) { vm.setQuery("không có kết quả") }
            assertEquals("INFORMATICS", awaitScreen(vm) { it.rows.isEmpty() }.subjects.single().key)
            withContext(Dispatchers.Main) { vm.setQuery(""); vm.setTab(HistoryTab.BOOKMARKS) }
            awaitScreen(vm) { it.tab == HistoryTab.BOOKMARKS && it.rows.isEmpty() }
            db.conversationDao().updateMessage(ai.copy(bookmark = true))
            assertEquals(id, awaitScreen(vm) { it.tab == HistoryTab.BOOKMARKS && it.rows.size == 1 }.rows.single().localId)
            db.conversationDao().updateMessage(ai.copy(bookmark = false))
            awaitScreen(vm) { it.tab == HistoryTab.BOOKMARKS && it.rows.isEmpty() }
        } finally {
            collector.cancelAndJoin()
            withContext(Dispatchers.Main) { vm.viewModelScope.cancel() }
        }
    }

    private suspend fun createViewModel(saved: SavedStateHandle) = withContext(Dispatchers.Main) {
        val xp = GamificationRepositoryImpl(db, db.gamificationDao(), db.profileDao(), db.configDao(),
            db.outboxDao(), Clock.systemUTC()) {}
        // Test này không lưu hội thoại ⇒ IChatRepository giả: gọi hàm nào cũng báo lỗi rõ ràng
        val chat = java.lang.reflect.Proxy.newProxyInstance(IChatRepository::class.java.classLoader,
            arrayOf(IChatRepository::class.java)) { _, method, _ -> error("Không dùng trong test: ${method.name}") } as IChatRepository
        HistoryViewModel(saved, SearchHistoryUseCase(repository), GetHistoryLibraryUseCase(repository),
            GetBookmarksUseCase(repository), ToggleBookmarkUseCase(repository),
            ObserveBookmarkReviewStatusUseCase(repository, xp), ToggleConversationFavoriteUseCase(chat))
    }
    private suspend fun awaitScreen(vm: HistoryViewModel, predicate: (HistoryScreen) -> Boolean = { true }): HistoryScreen =
        withTimeout(5000) { vm.uiState.mapNotNull { (it as? UiState.Success)?.data }.first(predicate) }

    private suspend fun conversation(title: String, subject: String?) =
        db.conversationDao().insertConversation(ConversationEntity(title = title, subject = subject,
            createdAt = now, updatedAt = now))
    private suspend fun message(id: Long, sender: String, content: String, bookmarked: Boolean = false): MessageEntity {
        val row = MessageEntity(conversationLocalId = id, sender = sender, content = content,
            bookmark = bookmarked, createdAt = now)
        return row.copy(localId = db.conversationDao().insertMessage(row))
    }
}
