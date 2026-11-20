package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.fakedata.FakeAccount
import com.aistudymentor.fakedata.HistoryAttachmentSampleSeeder
import com.aistudymentor.utils.AppResult
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*

class HistoryAttachmentSampleSeederTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: AppDatabase
    private lateinit var directory: File
    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        directory = File(context.filesDir,"attachments/seed-test-" + UUID.randomUUID())
    }
    @After fun close() { db.close(); directory.deleteRecursively() }

    @Test fun seedsOnceThroughRealDaoKeepsXpAndDoesNotRepairIntentionallyMissingFile(): Unit = runBlocking {
        db.profileDao().insert(ProfileEntity(userUid = FakeAccount.USER_UID, email = "demo@example.test",
            totalXp = 117, updatedAt = 1))
        val seed = HistoryAttachmentSampleSeeder(context, db, directory)
        assertTrue(seed.seedIfMissing(1_795_000_000_000L))
        val conversation = db.conversationDao().findConversationByUid(HistoryAttachmentSampleSeeder.MARKER_UID)!!
        val messages = db.conversationDao().observeMessages(conversation.localId).first()
        assertEquals(6, messages.size)
        assertEquals(1, messages.count { it.bookmark })
        assertTrue(messages.filter { it.sender == "user" }.all { it.requestState == "COMPLETED" })
        val files = HistoryAttachmentRepositoryImpl(context, db)
        val attached = messages.filter { it.localAttachmentUri != null }
        assertTrue(files.read(attached[0].uid,0,480,false) is AppResult.Success)
        assertEquals(2, (files.read(attached[1].uid,0,480,false) as AppResult.Success).data.pageCount)
        assertTrue(files.read(attached[2].uid,0,480,false) is AppResult.Error)
        assertFalse(seed.seedIfMissing(1_795_000_100_000L))
        assertEquals(messages, db.conversationDao().observeMessages(conversation.localId).first())
        File(attached[0].localAttachmentUri!!).delete()
        assertFalse(seed.seedIfMissing(1_795_000_200_000L))
        assertFalse(File(attached[0].localAttachmentUri!!).exists())
        assertEquals(117L, db.profileDao().get()!!.totalXp)
        assertEquals(0L, db.gamificationDao().sumXp())
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM outbox").use {
            assertTrue(it.moveToFirst()); assertEquals(0,it.getInt(0))
        }
    }

    @Test fun neverSeedsRealAccountOrCreatesFilesForIt(): Unit = runBlocking {
        db.profileDao().insert(ProfileEntity(userUid = "real", email = "real@example.test", updatedAt = 1))
        assertFalse(HistoryAttachmentSampleSeeder(context, db, directory).seedIfMissing(100))
        assertNull(db.conversationDao().findConversationByUid(HistoryAttachmentSampleSeeder.MARKER_UID))
        assertFalse(directory.exists())
    }
}
