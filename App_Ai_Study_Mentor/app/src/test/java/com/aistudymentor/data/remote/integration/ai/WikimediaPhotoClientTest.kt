package com.aistudymentor.data.remote.integration.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WikimediaPhotoClientTest {

    private fun fixture(name: String) = javaClass.getResource("/wikimedia/$name")!!.readText()

    private fun page(index: Int, title: String, mime: String = "image/jpeg", description: String = "", categories: String = "") = """
        {"index":$index,"title":"File:$title","imageinfo":[{"thumburl":"https://upload.example/$index.jpg","url":"https://upload.example/full$index.jpg",
         "mime":"$mime","descriptionurl":"https://commons.wikimedia.org/wiki/File:$index",
         "extmetadata":{"Artist":{"value":"<a href=\"x\">Tác giả $index</a>"},"LicenseShortName":{"value":"CC BY-SA 4.0"},
         "ImageDescription":{"value":"$description"},"Categories":{"value":"$categories"}}}]}
    """.trimIndent()

    private fun response(vararg pages: String) = """{"query":{"pages":[${pages.joinToString(",")}]}}"""

    @Test
    fun realCommonsResponsePicksAnOnTopicBitmap() {
        val card = WikimediaPhotoClient.pickBest(fixture("dien_bien_phu.json"), "Battle of Dien Bien Phu 1954", "Chiến dịch Điện Biên Phủ")
        assertNotNull(card)
        assertTrue(card!!.title, card.title.contains("Dien Bien Phu", ignoreCase = true))
        assertTrue(card.url, Regex("^https://(upload|thumb)\\.wikimedia\\.org/").containsMatchIn(card.url))
        assertTrue(card.page.startsWith("https://commons.wikimedia.org/"))
        assertEquals("Chiến dịch Điện Biên Phủ", card.caption)
    }

    @Test
    fun vietnameseAccentedTitlesMatchUnaccentedQuery() {
        val card = WikimediaPhotoClient.pickBest(fixture("van_mieu.json"), "Van Mieu Quoc Tu Giam Hanoi", "Văn Miếu – Quốc Tử Giám")
        assertNotNull(card)
        assertTrue(card!!.title, card.title.contains("Văn Miếu"))
        // Ảnh tiêu biểu xếp đầu được chọn, không phải biển tên phố "Junction of …" chỉ vì tên dài khớp nhiều từ.
        assertTrue(card.title, !card.title.startsWith("Junction"))
    }

    @Test
    fun prefersMoreKeywordMatchesThenSearchRank() {
        val card = WikimediaPhotoClient.pickBest(
            response(page(1, "Mitochondria.jpg"), page(2, "Animal cell mitochondria structure.jpg")),
            "animal cell mitochondria", "Ti thể"
        )
        assertEquals("Animal cell mitochondria structure", card?.title)
        assertEquals("Tác giả 2", card?.artist)
        assertEquals("CC BY-SA 4.0", card?.license)
    }

    @Test
    fun skipsSensitiveAndNonBitmapAndOffTopicResults() {
        val body = response(
            page(1, "Famine victims corpses 1945.jpg"),
            page(2, "Famine 1945 diagram.svg", mime = "image/svg+xml"),
            page(3, "Random landscape.jpg"),
            page(4, "Vietnamese Famine of 1945 rice queue.jpg")
        )
        assertEquals("Vietnamese Famine of 1945 rice queue", WikimediaPhotoClient.pickBest(body, "Vietnamese famine 1945", "Nạn đói 1945")?.title)
    }

    @Test
    fun blockedWordsMatchWholeWordsOnly() {
        val card = WikimediaPhotoClient.pickBest(response(page(1, "Sussex coast map.jpg")), "Sussex coast", "Bờ biển Sussex")
        assertNotNull(card)
    }

    @Test
    fun nothingRelevantOrBrokenJsonReturnsNull() {
        assertNull(WikimediaPhotoClient.pickBest(response(page(1, "Random landscape.jpg")), "photosynthesis leaf", "Quang hợp"))
        assertNull(WikimediaPhotoClient.pickBest("not json", "x y z", "c"))
    }
}
