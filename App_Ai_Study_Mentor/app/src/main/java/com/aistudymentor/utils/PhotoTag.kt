package com.aistudymentor.utils

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Base64

/** Ảnh thật lấy từ Wikimedia Commons kèm thông tin bản quyền để hiển thị nguồn. */
@Serializable
data class PhotoCard(
    val url: String,
    /** Chú thích tiếng Việt do AI đặt cho ảnh. */
    val caption: String,
    /** Tên tệp trên Commons (để học sinh đối chiếu ảnh đúng chủ đề). */
    val title: String = "",
    val artist: String = "",
    val license: String = "",
    /** Trang mô tả tệp trên Commons (ghi công tác giả theo giấy phép). */
    val page: String = ""
)

/**
 * Thẻ `<photo>` trong câu trả lời AI:
 * - AI viết yêu cầu: `<photo>từ khóa tìm ảnh | chú thích</photo>`.
 * - App thay bằng ảnh đã tìm: `<photo>@<base64 JSON của PhotoCard></photo>` (base64 không chứa `**`, `__`, `` ` ``
 *   nên sống sót qua các bước làm sạch Markdown khi lưu / đọc).
 * Hàm thuần ⇒ kiểm thử trên JVM.
 */
object PhotoTag {
    private val TAG = Regex("<photo>\\s*(.*?)\\s*</photo>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private const val RESOLVED_PREFIX = "@"
    private val json = Json { ignoreUnknownKeys = true }

    data class Request(val query: String, val caption: String)

    /** Yêu cầu tìm ảnh đầu tiên AI viết (bỏ qua thẻ đã tìm xong). */
    fun firstRequest(text: String): Request? = requests(text).firstOrNull()

    /** Mọi yêu cầu tìm ảnh AI viết, theo thứ tự xuất hiện, không trùng. */
    fun requests(text: String): List<Request> = TAG.findAll(text)
        .mapNotNull { parseRequest(it.groupValues[1]) }
        .distinct()
        .toList()

    /**
     * Thay TẠI CHỖ từng thẻ yêu cầu bằng [replacement] (`null` ⇒ bỏ thẻ); thẻ đã tìm xong giữ nguyên.
     * Nhờ vậy ảnh nằm ngay đoạn AI đặt nó, không bị dồn xuống cuối bài.
     */
    fun replaceRequests(text: String, replacement: (Request) -> String?): String =
        TAG.replace(text) { m ->
            when {
                decodeBody(m.groupValues[1]) != null -> m.value
                else -> parseRequest(m.groupValues[1])?.let(replacement) ?: ""
            }
        }.replace(Regex("\n{3,}"), "\n\n").trim()

    private fun parseRequest(raw: String): Request? {
        val body = raw.trim()
        if (body.isEmpty() || body.startsWith(RESOLVED_PREFIX)) return null
        val parts = body.split('|', limit = 2).map { it.trim() }
        val query = parts[0].take(120)
        return if (query.isBlank()) null else Request(query, parts.getOrNull(1)?.takeIf { it.isNotBlank() }?.take(160) ?: query)
    }

    fun contains(text: String): Boolean = text.contains("<photo>", ignoreCase = true)

    /** Bỏ mọi thẻ `<photo>` khỏi phần chữ. */
    fun strip(text: String): String =
        if (!contains(text)) text else TAG.replace(text, "").replace(Regex("\n{3,}"), "\n\n").trim()

    fun encode(card: PhotoCard): String =
        "<photo>$RESOLVED_PREFIX" + Base64.getEncoder().encodeToString(json.encodeToString(PhotoCard.serializer(), card).toByteArray()) + "</photo>"

    /** Ảnh đã tìm (thẻ `@…`) đầu tiên trong [text], hoặc `null`. */
    fun decodeFirst(text: String): PhotoCard? = TAG.findAll(text)
        .mapNotNull { decodeBody(it.groupValues[1]) }
        .firstOrNull()

    /** Các thẻ ảnh đã tìm xong (nguyên văn `<photo>@…</photo>`) trong [text], theo thứ tự. */
    fun resolvedTags(text: String): List<String> = TAG.findAll(text)
        .filter { decodeBody(it.groupValues[1]) != null }
        .map { it.value }
        .toList()

    /** Giải mã phần bên trong thẻ `<photo>@…</photo>`; thẻ yêu cầu hoặc hỏng ⇒ `null`. */
    fun decodeBody(raw: String): PhotoCard? {
        val body = raw.trim()
        if (!body.startsWith(RESOLVED_PREFIX)) return null
        return runCatching {
            json.decodeFromString(PhotoCard.serializer(), String(Base64.getDecoder().decode(body.removePrefix(RESOLVED_PREFIX))))
        }.getOrNull()
    }
}
