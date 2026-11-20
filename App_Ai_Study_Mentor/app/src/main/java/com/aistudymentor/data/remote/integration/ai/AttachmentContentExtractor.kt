package com.aistudymentor.data.remote.integration.ai

import android.content.Context
import android.graphics.BitmapFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * AI1 — đọc nội dung tệp đính kèm thành VĂN BẢN để AI chính (chỉ nhận chữ) trả lời.
 * Ảnh: ML Kit trên máy. PDF: đọc từng trang (tối đa [MAX_PAGES]) bằng ML Kit. Kết quả cache theo SHA-256 của tệp
 * + [PROCESSOR_VERSION] nên cùng một tệp gửi lần 2 không đọc lại. Không đủ chữ ⇒ `null` (ảnh vẽ / viết tay ⇒ để ChatGPT nhìn ảnh).
 */
@Singleton
class AttachmentContentExtractor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val ocr: OnDeviceOcr,
    private val pdf: PdfRasterizer
) {
    private val cacheDir get() = File(context.filesDir, "attachment_content_cache").apply { mkdirs() }

    suspend fun extract(path: String): String? = withContext(Dispatchers.IO) {
        val file = File(path)
        if (!file.exists() || !file.canRead()) return@withContext null
        val cached = File(cacheDir, sha256(file) + "_v" + PROCESSOR_VERSION + ".txt")
        if (cached.exists()) return@withContext cached.readText().takeIf { it.isNotBlank() }
        val text = if (file.extension.equals("pdf", true)) readPdf(file) else readImage(file)
        val clean = text.replace(Regex("[ \\t]+"), " ").replace(Regex("\\n{3,}"), "\n\n").trim()
        val ok = clean.count { it.isLetter() } >= MIN_LETTERS_TOTAL
        cached.writeText(if (ok) clean.take(MAX_CHARS) else "")   // lưu cả kết quả "không đủ chữ" để khỏi đọc lại
        if (ok) clean.take(MAX_CHARS) else null
    }

    private suspend fun readImage(file: File): String {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        var sample = 1
        while (opts.outWidth / sample > 2000) sample *= 2
        val bmp = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return ""
        return try { ocr.readText(bmp) } finally { bmp.recycle() }
    }

    private suspend fun readPdf(file: File): String {
        val pages = minOf(pdf.pageCount(file), MAX_PAGES)
        val sb = StringBuilder()
        for (i in 0 until pages) {
            val bmp = pdf.pageBitmap(file, i) ?: continue
            try { sb.append("[Trang ").append(i + 1).append("]\n").append(ocr.readText(bmp)).append("\n\n") } finally { bmp.recycle() }
        }
        return sb.toString()
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { ins -> val buf = ByteArray(8192); while (true) { val n = ins.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val PROCESSOR_VERSION = 2
        const val MAX_PAGES = 8
        const val MAX_CHARS = 12_000
        const val MIN_LETTERS_TOTAL = 15
    }
}
