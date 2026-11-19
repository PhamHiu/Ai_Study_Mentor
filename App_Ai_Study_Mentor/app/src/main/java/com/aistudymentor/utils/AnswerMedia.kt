package com.aistudymentor.utils

/**
 * Hình minh họa nằm XEN GIỮA bài trả lời: ảnh thật `<photo>@…</photo>`, đồ thị `<graph>…</graph>`,
 * sơ đồ `<diagram>…</diagram>`, ảnh AI sinh `<image>URL</image>`.
 *
 * [extract] thay mỗi thẻ bằng một dòng giữ chỗ riêng (`⟦M0⟧`, `⟦M1⟧`…) để phần chữ vẫn đi qua các bước làm sạch
 * Markdown / tách bước như cũ mà không làm hỏng mã đồ thị, sơ đồ hay chuỗi ảnh mã hóa; lúc dựng giao diện,
 * [pieces] cắt lại theo các dòng giữ chỗ để đặt hình đúng chỗ AI viết.
 */
object AnswerMedia {

    sealed interface Media {
        data class Photo(val card: PhotoCard) : Media
        data class Graph(val block: String) : Media
        data class Diagram(val code: String) : Media
        data class Image(val url: String) : Media
        /** Khối ```` ```ngôn ngữ … ``` ```` ⇒ thẻ code (giữ nguyên thụt lề, không đổi ký hiệu toán). */
        data class Code(val language: String, val code: String) : Media
        /** Bảng Markdown ⇒ khối riêng, phần chữ quanh bảng vẫn được tô tiêu đề / từ khóa như thường. */
        data class Table(val markdown: String) : Media
    }

    data class Extracted(val text: String, val media: List<Media>)

    sealed interface Piece {
        data class Text(val text: String) : Piece
        data class Visual(val media: Media) : Piece
    }

    const val MAX_PHOTOS = 4
    const val MAX_DIAGRAMS = 2
    const val MAX_GRAPHS = 2
    const val MAX_IMAGES = 1

    private val TAG = Regex(
        "<(photo|graph|diagram|image)>(.*?)</\\1>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val PLACEHOLDER = Regex("⟦M(\\d+)⟧")
    private val TABLE = Regex("(?m)(?:^[ \\t]*\\|[^\\n]*(?:\\n|$)){2,}")
    private val TABLE_SEPARATOR = Regex("(?m)^[ \\t]*\\|?[ \\t]*:?-{2,}")
    private val CODE = Regex("```[ \\t]*([\\w+#.-]*)[^\\n]*\\n(.*?)```", RegexOption.DOT_MATCHES_ALL)
    private val OPEN_TAG = Regex("<(photo|graph|diagram|image|genui)>", RegexOption.IGNORE_CASE)
    private val PARTIAL_TAG = Regex("<[a-zA-Z]{0,7}$")

    fun hasMedia(text: String): Boolean = TAG.containsMatchIn(text) || CODE.containsMatchIn(text)

    /** Thay mọi thẻ hình bằng dòng giữ chỗ; thẻ hỏng / vượt giới hạn / ảnh chưa tìm được ⇒ bỏ hẳn. */
    fun extract(markdown: String): Extracted {
        val media = ArrayList<Media>()
        val counts = HashMap<String, Int>()
        // Khối code tách TRƯỚC để mã bên trong không bị hiểu nhầm là thẻ hình hay bị đổi ký hiệu.
        val withoutCode = CODE.replace(markdown) { m ->
            val code = m.groupValues[2].trimEnd().trimStart('\n')
            if (code.isBlank()) "" else {
                media += Media.Code(m.groupValues[1].trim(), code)
                "\n⟦M${media.size - 1}⟧\n"
            }
        }
        val withoutTables = TABLE.replace(withoutCode) { m ->
            if (!TABLE_SEPARATOR.containsMatchIn(m.value)) m.value else {
                media += Media.Table(m.value.trim())
                "\n⟦M${media.size - 1}⟧\n"
            }
        }
        val text = TAG.replace(withoutTables) { m ->
            val kind = m.groupValues[1].lowercase()
            val body = m.groupValues[2]
            val limit = when (kind) {
                "photo" -> MAX_PHOTOS
                "graph" -> MAX_GRAPHS
                "diagram" -> MAX_DIAGRAMS
                else -> MAX_IMAGES
            }
            val item: Media? = when (kind) {
                "photo" -> PhotoTag.decodeBody(body)?.let { Media.Photo(it) }
                "graph" -> body.trim().takeIf { it.isNotEmpty() }?.let { Media.Graph(it) }
                "diagram" -> com.aistudymentor.utils.mermaid.DiagramBlock.sanitize(body).takeIf { it.isNotBlank() }?.let { Media.Diagram(it) }
                else -> body.trim().takeIf { it.startsWith("http://") || it.startsWith("https://") }?.let { Media.Image(it) }
            }
            val used = counts[kind] ?: 0
            if (item == null || used >= limit) {
                ""
            } else {
                counts[kind] = used + 1
                media += item
                "\n⟦M${media.size - 1}⟧\n"
            }
        }.replace(Regex("[ \t]*\n[ \t]*(⟦M\\d+⟧)[ \t]*\n[ \t]*"), "\n$1\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
        return Extracted(text, media)
    }

    /** Cắt [text] (đã qua [extract]) thành chuỗi khối chữ / hình theo đúng thứ tự. */
    fun pieces(text: String, media: List<Media>): List<Piece> {
        val out = ArrayList<Piece>()
        var last = 0
        PLACEHOLDER.findAll(text).forEach { m ->
            text.substring(last, m.range.first).trim('\n', ' ').takeIf { it.isNotBlank() }?.let { out += Piece.Text(it) }
            media.getOrNull(m.groupValues[1].toInt())?.let { out += Piece.Visual(it) }
            last = m.range.last + 1
        }
        text.substring(last).trim('\n', ' ').takeIf { it.isNotBlank() }?.let { out += Piece.Text(it) }
        return out
    }

    fun hasPlaceholder(text: String): Boolean = PLACEHOLDER.containsMatchIn(text)

    /** Bỏ dòng giữ chỗ (khi chỉ cần phần chữ). */
    fun stripPlaceholders(text: String): String =
        PLACEHOLDER.replace(text, "").replace(Regex("\n{3,}"), "\n\n").trim()

    /**
     * Chữ đang chảy về: thẻ hình đã đóng ⇒ một dòng báo đang chuẩn bị hình; thẻ mở chưa đóng ở cuối ⇒ cắt
     * từ đó (không nhá mã sơ đồ / đồ thị thô). Phần chữ sau hình vẫn tiếp tục hiện.
     */
    fun forStreaming(raw: String): String {
        val replaced = TAG.replace(raw) { "\n$STREAM_HINT\n" }
        val open = OPEN_TAG.find(replaced)
        val cut = if (open == null) replaced else replaced.substring(0, open.range.first)
        // Thẻ mới gõ được nửa chừng ("<pho") ⇒ chưa hiện.
        return PARTIAL_TAG.replace(cut, "")
    }

    const val STREAM_HINT = "🖼 Đang chuẩn bị hình minh họa…"
}
