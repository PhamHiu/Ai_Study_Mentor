package com.aistudymentor.utils

import com.aistudymentor.utils.AnswerMedia.Media
import com.aistudymentor.utils.AnswerMedia.Piece
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerMediaTest {
    private val famine = PhotoCard("https://upload.wikimedia.org/a.jpg", "Nạn đói 1945")
    private val assembly = PhotoCard("https://upload.wikimedia.org/b.jpg", "Quốc hội khóa I (1946)")

    @Test fun photosStayNextToTheirSection() {
        val answer = "1945: nạn đói.\n${PhotoTag.encode(famine)}\n1946: bầu Quốc hội.\n${PhotoTag.encode(assembly)}\nKết luận."
        val ex = AnswerMedia.extract(answer)
        assertEquals(
            listOf(
                Piece.Text("1945: nạn đói."), Piece.Visual(Media.Photo(famine)),
                Piece.Text("1946: bầu Quốc hội."), Piece.Visual(Media.Photo(assembly)),
                Piece.Text("Kết luận.")
            ),
            AnswerMedia.pieces(ex.text, ex.media)
        )
    }

    @Test fun graphAndDiagramKeepRawCodeAndOrder() {
        val answer = "Bước 1: lập bảng.\n<graph>\nx: -2..4\ny = x^2 - 2*x\n</graph>\nBước 2: sơ đồ.\n<diagram>\nflowchart TD\n  A --> B\n</diagram>"
        val ex = AnswerMedia.extract(answer)
        assertEquals(listOf(Media.Graph("x: -2..4\ny = x^2 - 2*x"), Media.Diagram("flowchart TD\n  A --> B")), ex.media)
        val pieces = AnswerMedia.pieces(ex.text, ex.media)
        assertEquals(Piece.Text("Bước 1: lập bảng."), pieces[0])
        assertEquals(Piece.Visual(ex.media[0]), pieces[1])
        assertEquals(Piece.Text("Bước 2: sơ đồ."), pieces[2])
        assertEquals(Piece.Visual(ex.media[1]), pieces[3])
    }

    @Test fun unresolvedPhotoRequestsAndOverLimitAreDropped() {
        val photos = (1..6).joinToString("\n") { PhotoTag.encode(PhotoCard("https://x/$it.jpg", "$it")) }
        val ex = AnswerMedia.extract("A\n<photo>chưa tìm | x</photo>\n$photos")
        assertEquals(AnswerMedia.MAX_PHOTOS, ex.media.size)
        assertFalse(ex.text.contains("<photo>"))
        assertEquals("A", AnswerMedia.stripPlaceholders(ex.text))
    }

    @Test fun plainTextHasNoMedia() {
        val ex = AnswerMedia.extract("Chỉ có chữ.")
        assertTrue(ex.media.isEmpty())
        assertEquals(listOf(Piece.Text("Chỉ có chữ.")), AnswerMedia.pieces(ex.text, ex.media))
    }

    @Test fun streamingKeepsTextAfterClosedTagAndCutsOpenOne() {
        val s = AnswerMedia.forStreaming("Đoạn 1\n<photo>Famine 1945 | Nạn đói</photo>\nĐoạn 2\n<diagram>\nflowchart")
        assertTrue(s.contains("Đoạn 1"))
        assertTrue(s.contains(AnswerMedia.STREAM_HINT))
        assertTrue(s.contains("Đoạn 2"))
        assertFalse(s.contains("flowchart"))
        assertFalse(s.contains("Famine"))
    }

    @Test fun replaceRequestsResolvesInPlace() {
        val text = "Mốc 1\n<photo>Famine 1945 | Nạn đói</photo>\nMốc 2\n<photo>Nothing | x</photo>\nHết"
        assertEquals(
            listOf(PhotoTag.Request("Famine 1945", "Nạn đói"), PhotoTag.Request("Nothing", "x")),
            PhotoTag.requests(text)
        )
        val out = PhotoTag.replaceRequests(text) { if (it.query == "Famine 1945") PhotoTag.encode(famine) else null }
        assertEquals("Mốc 1\n${PhotoTag.encode(famine)}\nMốc 2\n\nHết", out)
        assertEquals(listOf(PhotoTag.encode(famine)), PhotoTag.resolvedTags(out))
    }
}
