package com.aistudymentor.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.room.withTransaction
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.remote.dto.history.HistoryAttachmentPage
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*

/** Giai đoạn 1: chỉ tệp B đã sao chép vào files/attachments, không mở URL Storage/gọi mạng. */
@Singleton
class HistoryAttachmentRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: AppDatabase
) : IHistoryAttachmentRepository {
    override suspend fun read(messageUid: String, pageIndex: Int, maxEdge: Int, thumbnail: Boolean):
        AppResult<HistoryAttachmentPage> = withContext(Dispatchers.IO) {
        try {
            val (owner, message) = db.withTransaction {
                db.profileDao().get()?.userUid to db.conversationDao().findMessageByUid(messageUid)
            }
            if (owner == null || message == null) return@withContext missing("Tin nhắn không còn trên máy.")
            val raw = message.localAttachmentUri?.takeIf(String::isNotBlank)
                ?: return@withContext missing(if (message.imageUrl.isNullOrBlank())
                    "Tin nhắn không có tệp đính kèm." else
                    "Tệp chưa có bản lưu trên máy. Chưa hỗ trợ tải lại từ Storage ở giai đoạn này.")
            val uri = Uri.parse(raw)
            val file = when (uri.scheme) {
                null -> File(raw)
                "file" -> if (uri.authority.isNullOrBlank()) File(uri.path.orEmpty()) else null
                else -> null
            }?.canonicalFile ?: return@withContext missing("Tệp chưa có bản lưu trong bộ nhớ ứng dụng.")
            val root = File(context.filesDir, "attachments").canonicalFile
            if (!file.toPath().startsWith(root.toPath()) || file == root)
                return@withContext missing("Tệp không nằm trong thư mục đính kèm của ứng dụng.")
            if (!file.isFile || !file.canRead()) return@withContext missing("Tệp đã bị xóa hoặc không thể truy cập.")
            if (file.length() !in 1..AppConstants.Upload.MAX_BYTES)
                return@withContext invalid("Tệp rỗng hoặc vượt giới hạn 5 MiB.")
            val header = ByteArray(8)
            val count = file.inputStream().use { it.read(header) }
            val mime = when {
                count >= 5 && String(header, 0, 5, Charsets.US_ASCII) == "%PDF-" -> "application/pdf"
                count >= 3 && header[0] == 0xff.toByte() && header[1] == 0xd8.toByte() && header[2] == 0xff.toByte() -> "image/jpeg"
                count == 8 && header.contentEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 13, 10, 26, 10)) -> "image/png"
                else -> return@withContext invalid("Tệp bị hỏng hoặc không phải ảnh JPG/PNG/PDF được hỗ trợ.")
            }
            val edge = maxEdge.coerceIn(256, 1600)
            val result = if (mime == "application/pdf") {
                if (thumbnail) HistoryAttachmentPage(file.name, mime, null)
                else readPdf(file, pageIndex, edge)
            } else HistoryAttachmentPage(file.name, mime, readImage(file, edge))
            ensureActive()
            // Không phát tệp cũ nếu phiên/Room đổi trong lúc native decoder đang chạy.
            val stillOwned = db.withTransaction {
                db.profileDao().get()?.userUid == owner &&
                    db.conversationDao().findMessageByUid(messageUid)?.localAttachmentUri == message.localAttachmentUri
            }
            if (!stillOwned) return@withContext missing("Dữ liệu đã thay đổi. Vui lòng mở lại hội thoại.")
            AppResult.Success(result)
        } catch (error: CancellationException) { throw error }
        catch (_: FileNotFoundException) { missing("Tệp đã bị xóa hoặc không thể truy cập.") }
        catch (_: SecurityException) { invalid("Không thể mở tệp. PDF có thể đang khóa hoặc quyền truy cập đã mất.") }
        catch (_: OutOfMemoryError) { invalid("Ảnh quá lớn để hiển thị. Hãy dùng tệp có kích thước nhỏ hơn.") }
        catch (_: Exception) { invalid("Không đọc được tệp. Tệp có thể bị hỏng hoặc PDF đang khóa.") }
    }

    private fun readPdf(file: File, requestedPage: Int, edge: Int): HistoryAttachmentPage =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                require(renderer.pageCount > 0)
                val index = requestedPage.coerceIn(0, renderer.pageCount - 1)
                renderer.openPage(index).use { page ->
                    val scale = edge.toFloat() / maxOf(page.width, page.height).coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1),
                        (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    HistoryAttachmentPage(file.name, "application/pdf", bitmap, index, renderer.pageCount)
                }
            }
        }

    private fun readImage(file: File, edge: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0 &&
            bounds.outWidth.toLong() * bounds.outHeight <= 80_000_000L)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > edge * 2) sample *= 2
        val decoded = requireNotNull(BitmapFactory.decodeFile(file.path,
            BitmapFactory.Options().apply { inSampleSize = sample }))
        val longest = maxOf(decoded.width, decoded.height)
        val fitted = if (longest <= edge) decoded else Bitmap.createScaledBitmap(decoded,
            (decoded.width.toLong() * edge / longest).toInt().coerceAtLeast(1),
            (decoded.height.toLong() * edge / longest).toInt().coerceAtLeast(1), true)
                .also { if (it !== decoded) decoded.recycle() }
        val orientation = runCatching { file.inputStream().use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val transform = Matrix().apply {
            when (orientation) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
                ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
                ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(-90f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(-90f)
            }
        }
        return if (transform.isIdentity) fitted else Bitmap.createBitmap(fitted, 0, 0,
            fitted.width, fitted.height, transform, true).also { if (it !== fitted) fitted.recycle() }
    }

    private fun missing(message: String) = AppResult.Error(AppConstants.ErrorCode.NO_DATA, message)
    private fun invalid(message: String) = AppResult.Error(AppConstants.ErrorCode.VALIDATION, message)
}
