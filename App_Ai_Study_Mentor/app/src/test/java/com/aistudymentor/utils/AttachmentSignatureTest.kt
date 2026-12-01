package com.aistudymentor.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** DEF-05 / FILE-02: tệp đổi đuôi (chữ ký đầu tệp không khớp MIME) phải bị từ chối. */
class AttachmentSignatureTest {

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test
    fun pngThat_HopLe() =
        assertTrue(AttachmentSignature.matches("image/png", bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)))

    @Test
    fun jpegThat_HopLe() = assertTrue(AttachmentSignature.matches("image/jpeg", bytes(0xFF, 0xD8, 0xFF, 0xE0)))

    @Test
    fun pdfThat_HopLe() = assertTrue(AttachmentSignature.matches("application/pdf", "%PDF-1.7".toByteArray()))

    @Test
    fun tepChuDoiDuoiPng_BiTuChoi() =
        assertFalse(AttachmentSignature.matches("image/png", "day khong ".toByteArray()))

    @Test
    fun anhPngDoiDuoiPdf_BiTuChoi() =
        assertFalse(AttachmentSignature.matches("application/pdf", bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)))

    @Test
    fun tepRongHoacKieuLa_BiTuChoi() {
        assertFalse(AttachmentSignature.matches("image/png", ByteArray(0)))
        assertFalse(AttachmentSignature.matches("application/msword", "PK".toByteArray()))
    }
}
