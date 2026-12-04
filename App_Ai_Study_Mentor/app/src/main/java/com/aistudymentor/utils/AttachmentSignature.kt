package com.aistudymentor.utils

/**
 * Kiểm tra "chữ ký" đầu tệp có khớp kiểu MIME đã khai báo không (FILE-02, DEF-05).
 * Kiểu MIME do hệ thống đoán theo đuôi tệp ⇒ tệp chữ đổi đuôi thành .png vẫn qua được; chữ ký đầu tệp thì không.
 * Hàm thuần (không dùng Android) ⇒ test được bằng JUnit.
 */
object AttachmentSignature {

    private val PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val JPEG = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
    private val PDF = "%PDF-".toByteArray(Charsets.US_ASCII)

    /** Số byte đầu cần đọc để kiểm tra. */
    const val HEADER_BYTES = 8

    fun matches(mimeType: String, header: ByteArray): Boolean {
        val signature = when (mimeType) {
            "image/png" -> PNG
            "image/jpeg" -> JPEG
            "application/pdf" -> PDF
            else -> return false
        }
        return header.size >= signature.size && signature.indices.all { header[it] == signature[it] }
    }
}
