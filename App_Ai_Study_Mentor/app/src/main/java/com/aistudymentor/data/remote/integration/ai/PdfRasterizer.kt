package com.aistudymentor.data.remote.integration.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Dựng TRANG ĐẦU của PDF thành ảnh (bằng `PdfRenderer` của Android, không thêm thư viện).
 * Dùng cho: (1) OpenAI dự phòng chỉ nhận ảnh nên PDF được đổi sang ảnh trang 1 thay vì mất tệp;
 * (2) đọc chữ trang 1 trên máy để kiểm tra câu hỏi trùng.
 */
@Singleton
class PdfRasterizer @Inject constructor(
    @ApplicationContext private val context: Context
) {

    /** Trang đầu của PDF [pdfBytes] thành bitmap rộng tối đa [maxWidth] px (nền trắng). `null` nếu PDF hỏng / không dựng được. */
    fun firstPageBitmap(pdfBytes: ByteArray, maxWidth: Int = DEFAULT_MAX_WIDTH): Bitmap? {
        val temp = File(context.cacheDir, "pdf_${UUID.randomUUID()}.pdf")
        return try {
            temp.writeBytes(pdfBytes)
            firstPageBitmap(temp, maxWidth)
        } catch (e: Exception) {
            Log.w(TAG, "Không dựng được trang PDF: ${e.message}")
            null
        } finally {
            temp.delete()
        }
    }

    fun firstPageBitmap(pdfFile: File, maxWidth: Int = DEFAULT_MAX_WIDTH): Bitmap? = try {
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                if (renderer.pageCount <= 0) return null
                renderer.openPage(0).use { page ->
                    val scale = maxWidth.toFloat() / page.width.coerceAtLeast(1)
                    val width = maxWidth
                    val height = (page.height * scale).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    Canvas(bitmap).drawColor(Color.WHITE)   // PDF nền trong suốt ⇒ tô trắng cho OCR / AI đọc rõ
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }
    } catch (e: Exception) {
        Log.w(TAG, "Không dựng được trang PDF: ${e.message}")
        null
    }

    /** Số trang PDF (0 nếu hỏng). */
    fun pageCount(pdfFile: File): Int = try {
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { it.pageCount } }
    } catch (e: Exception) { 0 }

    /** Trang [index] (từ 0) của PDF thành bitmap rộng [maxWidth] px; `null` nếu lỗi. */
    fun pageBitmap(pdfFile: File, index: Int, maxWidth: Int = DEFAULT_MAX_WIDTH): Bitmap? = try {
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                if (index !in 0 until renderer.pageCount) return null
                renderer.openPage(index).use { page ->
                    val height = (page.height * (maxWidth.toFloat() / page.width.coerceAtLeast(1))).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(maxWidth, height, Bitmap.Config.ARGB_8888)
                    Canvas(bitmap).drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }
    } catch (e: Exception) { null }

    /** Trang đầu của PDF thành JPEG (chất lượng 80) để gửi AI chỉ nhận ảnh. */
    fun firstPageJpeg(pdfBytes: ByteArray, maxWidth: Int = DEFAULT_MAX_WIDTH): ByteArray? {
        val bitmap = firstPageBitmap(pdfBytes, maxWidth) ?: return null
        return try {
            ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
                out.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }

    companion object {
        private const val TAG = "PdfRasterizer"
        const val DEFAULT_MAX_WIDTH = 1536
    }
}
