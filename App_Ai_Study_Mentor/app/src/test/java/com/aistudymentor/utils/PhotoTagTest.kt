package com.aistudymentor.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoTagTest {

    @Test
    fun readsQueryAndCaptionFromAiRequest() {
        val req = PhotoTag.firstRequest("Ý nghĩa lịch sử…\n<photo>Battle of Dien Bien Phu 1954 | Chiến thắng Điện Biên Phủ</photo>")
        assertEquals(PhotoTag.Request("Battle of Dien Bien Phu 1954", "Chiến thắng Điện Biên Phủ"), req)
    }

    @Test
    fun captionFallsBackToQuery() {
        assertEquals("Mitochondria", PhotoTag.firstRequest("<photo>Mitochondria</photo>")?.caption)
        assertNull(PhotoTag.firstRequest("<photo> | chỉ có chú thích</photo>"))
    }

    @Test
    fun encodedCardRoundTripsAndSurvivesMarkdownCleanup() {
        val card = PhotoCard("https://upload.wikimedia.org/a/b/My__file.jpg", "Chú thích **đậm**", "My file", "Tác giả", "CC BY-SA 4.0", "https://commons.wikimedia.org/wiki/File:My_file.jpg")
        val stored = "Lời giải.\n\n" + PhotoTag.encode(card)
        // Các bước làm sạch Markdown khi lưu / đọc tin nhắn không được làm hỏng thẻ ảnh.
        val cleaned = stored.replace("**", "").replace("__", "").replace("`", "")
        assertEquals(card, PhotoTag.decodeFirst(cleaned))
        assertNull(PhotoTag.firstRequest(cleaned))
    }

    @Test
    fun stripRemovesAllPhotoTags() {
        val text = "A\n\n<photo>x | y</photo>\n\n\nB " + PhotoTag.encode(PhotoCard("u", "c"))
        assertEquals("A\n\nB", PhotoTag.strip(text))
        assertFalse(PhotoTag.contains(PhotoTag.strip(text)))
    }
}
