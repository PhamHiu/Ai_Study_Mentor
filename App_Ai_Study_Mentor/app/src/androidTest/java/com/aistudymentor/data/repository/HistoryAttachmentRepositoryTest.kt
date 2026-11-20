package com.aistudymentor.data.repository

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.media.ExifInterface
import android.net.Uri
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.*
import com.aistudymentor.data.remote.dto.history.HistoryAttachmentPage
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*

class HistoryAttachmentRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: AppDatabase
    private lateinit var repository: HistoryAttachmentRepositoryImpl
    private lateinit var directory: File
    private var conversation = 0L

    @Before fun setup(): Unit = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        db.profileDao().insert(ProfileEntity(userUid = "attachment-test", email = "files@example.test",
            totalXp = 117, updatedAt = 1))
        conversation = db.conversationDao().insertConversation(ConversationEntity(
            title = "Tệp tự tạo để test", createdAt = 1, updatedAt = 1))
        directory = File(context.filesDir, "attachments/test-" + UUID.randomUUID()).apply { mkdirs() }
        repository = HistoryAttachmentRepositoryImpl(context, db)
    }
    @After fun close() { db.close(); directory.deleteRecursively() }

    private suspend fun message(path: String? = null, remote: String? = null): String {
        val row = MessageEntity(conversationLocalId = conversation, sender = "user", content = "Đề bài test",
            localAttachmentUri = path, imageUrl = remote, createdAt = 1)
        db.conversationDao().insertMessage(row)
        return row.uid
    }
    private fun image(name: String = "test.png", width: Int = 320, height: Int = 160): File =
        File(directory, name).apply {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.BLUE)
            outputStream().use { bitmap.compress(if (name.endsWith(".jpg")) Bitmap.CompressFormat.JPEG
                else Bitmap.CompressFormat.PNG, 92, it) }
            bitmap.recycle()
        }
    private fun pdf(): File = File(directory, "de-bai.pdf").apply {
        val document = PdfDocument()
        try {
            repeat(2) { index ->
                val page = document.startPage(PdfDocument.PageInfo.Builder(300, 420, index + 1).create())
                page.canvas.drawColor(if (index == 0) Color.RED else Color.BLUE)
                document.finishPage(page)
            }
            outputStream().use { document.writeTo(it) }
        } finally { document.close() }
    }
    private suspend fun read(uid: String, page: Int = 0, preview: Boolean = false) =
        repository.read(uid, page, 480, preview)
    private fun success(result: AppResult<HistoryAttachmentPage>) =
        (result as AppResult.Success).data
    private fun error(result: AppResult<HistoryAttachmentPage>) = result as AppResult.Error

    @Test fun pngAndJpegAreReadLocallyAndDoNotMutateXpBookmarkOrOutbox(): Unit = runBlocking {
        for (name in listOf("de.png", "de.jpg")) {
            val uid = message(image(name).path)
            val page = success(read(uid))
            assertEquals(name, page.displayName)
            assertNotNull(page.bitmap)
            assertEquals(320, page.bitmap!!.width)
            assertFalse(db.conversationDao().findMessageByUid(uid)!!.bookmark)
            assertEquals(1, db.conversationDao().findMessageByUid(uid)!!.rowVersion)
            assertEquals(1, page.pageCount)
            assertEquals(0, page.pageIndex)
        }
        assertEquals(117L, db.profileDao().get()!!.totalXp)
        assertEquals(0L, db.gamificationDao().sumXp())
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM outbox").use {
            assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0))
        }
    }

    @Test fun fileUriIsAcceptedAndLargeImageIsBoundedBeforeDisplay(): Unit = runBlocking {
        val uid = message(Uri.fromFile(image(width = 2400, height = 1600)).toString())
        val page = success(read(uid, preview = true))
        assertTrue(maxOf(page.bitmap!!.width, page.bitmap.height) <= 480)
    }

    @Test fun cameraExifRotationIsApplied(): Unit = runBlocking {
        val jpeg = image("camera.jpg")
        ExifInterface(jpeg.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        val page = success(read(message(jpeg.path)))
        assertEquals(160, page.bitmap!!.width)
        assertEquals(320, page.bitmap.height)
    }

    @Test fun pdfPreviewDoesNotRenderAndPagesClampAndKeepCorrectContent(): Unit = runBlocking {
        val uid = message(pdf().path)
        val preview = success(read(uid, preview = true))
        assertEquals("application/pdf", preview.mimeType)
        assertNull(preview.bitmap)
        val first = success(read(uid))
        assertEquals(2, first.pageCount)
        assertEquals(Color.RED, first.bitmap!!.getPixel(20, 20))
        val last = success(read(uid, 500))
        assertEquals(1, last.pageIndex)
        assertEquals(Color.BLUE, last.bitmap!!.getPixel(20, 20))
        // Mở nhiều lần xác minh descriptor/page luôn được đóng, không giữ native renderer.
        repeat(8) { assertNotNull(success(read(uid, it % 2)).bitmap) }
    }

    @Test fun missingMessageAndMissingAttachmentHaveClearNoDataErrors(): Unit = runBlocking {
        assertEquals(AppConstants.ErrorCode.NO_DATA, error(read("does-not-exist")).code)
        assertEquals(AppConstants.ErrorCode.NO_DATA, error(read(message())).code)
        assertEquals(AppConstants.ErrorCode.NO_DATA, error(read(message(File(directory,"missing.jpg").path))).code)
    }

    @Test fun remoteOnlyAndContentOrHttpReferencesDoNotFetchNetwork(): Unit = runBlocking {
        assertEquals(AppConstants.ErrorCode.NO_DATA, error(read(message(remote = "user/test.pdf"))).code)
        for (path in listOf("https://example.test/file.jpg", "content://missing.provider/document/1")) {
            assertEquals(AppConstants.ErrorCode.NO_DATA, error(read(message(path))).code)
        }
    }

    @Test fun pathsOutsideAttachmentsIncludingTraversalAreRefused(): Unit = runBlocking {
        val external = File(context.filesDir, "outside-" + UUID.randomUUID() + ".png")
        try {
            image().copyTo(external)
            assertEquals(AppConstants.ErrorCode.NO_DATA, error(read(message(external.path))).code)
            val traversal = File(directory, "../../" + external.name).absolutePath
            assertEquals(AppConstants.ErrorCode.NO_DATA, error(read(message(traversal))).code)
        } finally { external.delete() }
    }

    @Test fun emptyOversizedAndSpoofedFilesFailWithoutBitmap(): Unit = runBlocking {
        val empty = File(directory, "empty.pdf").apply { writeBytes(byteArrayOf()) }
        val big = File(directory,"too-big.jpg").apply {
            RandomAccessFile(this, "rw").use { it.setLength(AppConstants.Upload.MAX_BYTES + 1) }
        }
        val fake = File(directory,"fake.png").apply { writeText("not an image") }
        for (file in listOf(empty,big,fake))
            assertEquals(AppConstants.ErrorCode.VALIDATION, error(read(message(file.path))).code)
    }

    @Test fun corruptPdfAndImageShowReadErrors(): Unit = runBlocking {
        val badPdf = File(directory, "bad.pdf").apply { writeText("%PDF-1.4\ncorrupt") }
        val badPng = File(directory, "bad.png").apply {
            writeBytes(byteArrayOf(0x89.toByte(),0x50,0x4e,0x47,13,10,26,10))
        }
        for (file in listOf(badPdf,badPng))
            assertEquals(AppConstants.ErrorCode.VALIDATION, error(read(message(file.path))).code)
    }

    @Test fun deletingFileAfterPreviewCanRetryWithoutRemovingMessage(): Unit = runBlocking {
        val file = image()
        val uid = message(file.path)
        assertNotNull(success(read(uid, preview = true)).bitmap)
        file.delete()
        assertEquals(AppConstants.ErrorCode.NO_DATA, error(read(uid)).code)
        assertNotNull(db.conversationDao().findMessageByUid(uid))
        image()
        assertNotNull(success(read(uid)).bitmap)
    }

    @Test fun removedConversationOrProfileCannotOpenOldFile(): Unit = runBlocking {
        val uid = message(image().path)
        db.withTransaction { db.openHelper.writableDatabase.execSQL("DELETE FROM users") }
        assertEquals(AppConstants.ErrorCode.NO_DATA, error(read(uid)).code)
        db.profileDao().insert(ProfileEntity(userUid = "other", email = "other@example.test", updatedAt = 1))
        db.withTransaction { db.openHelper.writableDatabase.execSQL("DELETE FROM conversations") }
        assertEquals(AppConstants.ErrorCode.NO_DATA, error(read(uid)).code)
    }
}
