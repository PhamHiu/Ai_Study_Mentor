package com.aistudymentor.usecase.chat.genui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Bóc + đọc JSON GenUI do AI trả về thành [GenUiResponse] một cách KHOAN DUNG:
 * sai định dạng, thiếu khóa, dư khóa, loại block lạ ⇒ không ném lỗi mà trả null hoặc bỏ qua phần hỏng.
 * KHÔNG validate giới hạn ở đây — việc đó để [GenUiSchemaValidator]. KHÔNG chạy bất kỳ nội dung nào.
 */
object GenUiParser {

    /** Nội dung GenUI được bọc trong cặp marker này để sống sót qua bước lọc Markdown ("<>" không bị cắt). */
    const val MARKER_OPEN = "<genui>"
    const val MARKER_CLOSE = "</genui>"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Lấy chuỗi JSON nằm giữa cặp marker; null nếu không có marker hợp lệ. */
    fun extractMarked(raw: String): String? {
        val open = raw.indexOf(MARKER_OPEN)
        if (open < 0) return null
        val close = raw.indexOf(MARKER_CLOSE, open + MARKER_OPEN.length)
        if (close <= open) return null
        return raw.substring(open + MARKER_OPEN.length, close).trim().takeIf { it.isNotEmpty() }
    }

    /**
     * Đọc trực tiếp tin nhắn: nếu có marker thì bóc phần trong marker rồi parse.
     * Trả null khi không phải GenUI hoặc không đọc được ⇒ gọi phía dùng fallback về render thường.
     */
    fun parseFromMessage(raw: String): GenUiResponse? = extractMarked(raw)?.let { parse(it) }

    /** Parse chuỗi JSON GenUI. Tự dò object `{...}` ngoài cùng để bỏ chữ thừa quanh nó. */
    fun parse(rawJson: String): GenUiResponse? {
        val slice = sliceJsonObject(rawJson) ?: return null
        val obj = runCatching { json.parseToJsonElement(slice).jsonObject }.getOrNull() ?: return null

        val blocksArr = obj["blocks"]?.asArrayOrNull() ?: return null
        val blocks = blocksArr.mapIndexedNotNull { i, el -> parseBlock(el, i) }
        if (blocks.isEmpty()) return null

        return GenUiResponse(
            schemaVersion = obj["schemaVersion"]?.asIntOrNull() ?: GenUiResponse.CURRENT_SCHEMA_VERSION,
            blocks = blocks,
            suggestedQuestions = obj["suggestedQuestions"]?.asArrayOrNull()
                ?.mapNotNull { parseSuggested(it) }.orEmpty()
        )
    }

    private fun parseBlock(el: JsonElement, index: Int): GenUiBlock? {
        val o = el.asObjectOrNull() ?: return null
        val type = o["type"]?.asStringOrNull()?.trim()?.lowercase() ?: return null
        val id = o["id"]?.asStringOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: "b$index"
        return when (type) {
            "markdown", "text" -> o.str("text", "content")?.let { GenUiBlock.Markdown(id, it) }
            "equation" -> o.str("latex", "source")?.let { GenUiBlock.Equation(id, it) }
            "notice" -> o.str("text", "content")?.let {
                GenUiBlock.Notice(id, NoticeStyle.from(o["style"]?.asStringOrNull()), it)
            }
            "table" -> parseTable(o, id)
            "diagram", "mermaid", "flowchart" ->
                o.str("code", "mermaid", "text")?.let { GenUiBlock.Diagram(id, it) }
            "graph", "plot", "function" ->
                o.str("spec", "functions", "code", "text")?.let { GenUiBlock.Graph(id, it) }
            "image", "illustration" ->
                o.str("url", "src")?.let {
                    GenUiBlock.Image(id, it, o["caption"]?.asStringOrNull()?.trim()?.takeIf { c -> c.isNotEmpty() })
                }
            else -> GenUiBlock.Unsupported(id, type)
        }
    }

    private fun parseTable(o: JsonObject, id: String): GenUiBlock? {
        val headers = o["headers"]?.asArrayOrNull()?.mapNotNull { it.asStringOrNull() } ?: return null
        val rows = o["rows"]?.asArrayOrNull()?.map { rowEl ->
            rowEl.asArrayOrNull()?.map { it.asStringOrNull().orEmpty() } ?: emptyList()
        } ?: emptyList()
        return GenUiBlock.Table(id, headers, rows, o["caption"]?.asStringOrNull()?.trim()?.takeIf { it.isNotEmpty() })
    }

    private fun parseSuggested(el: JsonElement): GenUiSuggestedQuestion? {
        val o = el.asObjectOrNull() ?: return null
        val label = o.str("label", "title") ?: return null
        val prompt = o["prompt"]?.asStringOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: label
        return GenUiSuggestedQuestion(label, prompt)
    }

    /** Cắt lấy object JSON ngoài cùng (`{` đầu … `}` cuối) để bỏ phần chữ thừa (vd code fence). */
    private fun sliceJsonObject(raw: String): String? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        return if (start in 0 until end) raw.substring(start, end + 1) else null
    }

    // --- tiện ích đọc JsonElement an toàn (không ném lỗi) ---

    private fun JsonObject.str(vararg keys: String): String? {
        for (k in keys) this[k]?.asStringOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        return null
    }

    private fun JsonElement.asObjectOrNull(): JsonObject? = runCatching { jsonObject }.getOrNull()
    private fun JsonElement.asArrayOrNull(): JsonArray? = runCatching { jsonArray }.getOrNull()
    private fun JsonElement.asPrimitiveOrNull(): JsonPrimitive? = runCatching { jsonPrimitive }.getOrNull()
    private fun JsonElement.asStringOrNull(): String? = asPrimitiveOrNull()?.content
    private fun JsonElement.asIntOrNull(): Int? = asPrimitiveOrNull()?.content?.trim()?.toIntOrNull()
}
