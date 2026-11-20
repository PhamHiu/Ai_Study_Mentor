package com.aistudymentor.fakedata

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.room.withTransaction
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.utils.AppConstants
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Chỉ debug + FakeAccount: ảnh, PDF hai trang và đường dẫn đã mất; không sửa XP/Outbox. */
@Singleton
class HistoryAttachmentSampleSeeder internal constructor(
    private val context: Context,
    private val db: AppDatabase,
    private val directory: File
) {
    @Inject constructor(@ApplicationContext context: Context, db: AppDatabase) :
        this(context, db, File(context.filesDir, "attachments/demo-history-v1"))

    suspend fun seedIfMissing(now: Long): Boolean = withContext(Dispatchers.IO) {
        if (db.profileDao().get()?.userUid != FakeAccount.USER_UID ||
            db.conversationDao().findConversationByUid(MARKER_UID) != null) return@withContext false
        directory.mkdirs()
        val photo = File(directory, "de_bai_mau.jpg")
        if (!photo.exists()) {
            val bitmap = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 42f }
            canvas.drawText("DE BAI MAU - KHONG GOI AI", 50f, 100f, paint)
            canvas.drawText("Giai: x^2 - 5x + 6 = 0", 50f, 200f, paint)
            canvas.drawText("Thu phong to de doc de bai.", 50f, 310f, paint)
            photo.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            bitmap.recycle()
        }
        val pdf = File(directory, "tai_lieu_on_tap_mau.pdf")
        if (!pdf.exists()) {
            val document = PdfDocument()
            try {
            repeat(2) { index ->
                val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, index + 1).create())
                page.canvas.drawColor(Color.WHITE)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 24f }
                page.canvas.drawText("TAI LIEU ON TAP MAU - TRANG " + (index + 1), 36f, 75f, paint)
                page.canvas.drawText(if (index == 0) "De: x^2 - 5x + 6 = 0" else "Dap an: x = 2 hoac x = 3",
                    36f, 150f, paint)
                page.canvas.drawText("Dung Trang truoc / Trang sau de xem.", 36f, 220f, paint)
                document.finishPage(page)
            }
            pdf.outputStream().use { document.writeTo(it) }
            } finally { document.close() }
        }
        db.withTransaction {
            if (db.profileDao().get()?.userUid != FakeAccount.USER_UID ||
                db.conversationDao().findConversationByUid(MARKER_UID) != null) return@withTransaction false
            // Câu hỏi cũ ngoài tuần hiện tại; updatedAt mới để dễ tìm trong Lịch sử.
            val created = now - 21L * 86_400_000
            val conversation = db.conversationDao().insertConversation(ConversationEntity(
                uid = MARKER_UID, title = "[Mẫu] Xem ảnh và PDF khi ôn tập",
                subject = AppConstants.Subject.MATH, createdAt = created, updatedAt = now))
            val samples = listOf(
                photo to "Ảnh đề bài mẫu: chạm để phóng to.",
                pdf to "Tài liệu PDF mẫu có hai trang.",
                File(directory, "tep_da_xoa_mau.png") to "Tệp mẫu đã bị xóa để kiểm tra thông báo lỗi.")
            for ((index, sample) in samples.withIndex()) {
                db.conversationDao().insertMessage(MessageEntity(conversationLocalId = conversation,
                    sender = "user", content = sample.second, localAttachmentUri = sample.first.path,
                    requestId = UUID.randomUUID().toString(), requestState = AppConstants.RequestState.COMPLETED,
                    createdAt = created + index * 2))
                db.conversationDao().insertMessage(MessageEntity(conversationLocalId = conversation,
                    sender = "ai", content = "**Dữ liệu mẫu để thử trình xem.**\n\n" +
                        "Đáp án ví dụ: **x = 2 hoặc x = 3**. Không có lệnh gọi AI hay cộng XP tự động.",
                    bookmark = index == 0, createdAt = created + index * 2 + 1))
            }
            true
        }
    }
    companion object { const val MARKER_UID = "2a762af0-4ba3-4ee9-b3b5-6dbb0b677f1e" }
}
