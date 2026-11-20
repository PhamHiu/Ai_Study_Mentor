package com.aistudymentor.usecase.chat.genui

/**
 * Chuẩn hóa + áp giới hạn an toàn cho [GenUiResponse] sau khi parse.
 * Cắt bớt, đệm, bỏ phần rác để renderer luôn nhận dữ liệu hợp lệ. KHÔNG hỗ trợ ⇒ loại bỏ block.
 * Trả null khi không còn block nào hợp lệ ⇒ phía dùng fallback về render thường.
 */
object GenUiSchemaValidator {

    const val MAX_BLOCKS = 12
    const val MAX_TEXT = 4000
    const val MAX_LATEX = 1000
    const val MAX_TABLE_ROWS = 40
    const val MAX_TABLE_COLS = 8
    const val MAX_SUGGESTED = 3
    const val MAX_SUGGESTED_LABEL = 120
    const val MAX_SUGGESTED_PROMPT = 500
    const val MAX_GRAPH = 600
    const val MAX_URL = 2000

    fun validate(resp: GenUiResponse): GenUiResponse? {
        val blocks = resp.blocks.asSequence()
            .mapNotNull { sanitize(it) }
            .take(MAX_BLOCKS)
            .toList()
        if (blocks.isEmpty()) return null

        val suggested = resp.suggestedQuestions.asSequence()
            .mapNotNull { q ->
                val label = q.label.trim()
                val prompt = q.prompt.trim()
                if (label.isEmpty() || prompt.isEmpty()) null
                else GenUiSuggestedQuestion(label.take(MAX_SUGGESTED_LABEL), prompt.take(MAX_SUGGESTED_PROMPT))
            }
            .take(MAX_SUGGESTED)
            .toList()

        return resp.copy(blocks = blocks, suggestedQuestions = suggested)
    }

    private fun sanitize(b: GenUiBlock): GenUiBlock? = when (b) {
        is GenUiBlock.Markdown ->
            b.text.trim().takeIf { it.isNotEmpty() }?.let { b.copy(text = it.take(MAX_TEXT)) }
        is GenUiBlock.Equation ->
            b.latex.trim().takeIf { it.isNotEmpty() }?.let { b.copy(latex = it.take(MAX_LATEX)) }
        is GenUiBlock.Notice ->
            b.text.trim().takeIf { it.isNotEmpty() }?.let { b.copy(text = it.take(MAX_TEXT)) }
        is GenUiBlock.Table -> sanitizeTable(b)
        is GenUiBlock.Diagram ->
            com.aistudymentor.utils.mermaid.DiagramBlock.sanitize(b.code)
                .takeIf { it.isNotEmpty() }?.let { b.copy(code = it) }
        is GenUiBlock.Graph ->
            b.spec.trim().takeIf { it.isNotEmpty() }?.let { b.copy(spec = it.take(MAX_GRAPH)) }
        is GenUiBlock.Image -> {
            val u = b.url.trim()
            // Chỉ nhận URL http(s) để chặn file://, data:, javascript:… (Coil cũng chỉ tải http(s)).
            if (u.startsWith("http://", true) || u.startsWith("https://", true)) {
                b.copy(url = u.take(MAX_URL), caption = b.caption?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_TEXT))
            } else null
        }
        is GenUiBlock.Unsupported -> null // block chưa hỗ trợ ⇒ bỏ qua an toàn
    }

    /** Ép mỗi dòng đúng số cột (đệm "" hoặc cắt), bỏ dòng trống, giới hạn số cột/dòng. */
    private fun sanitizeTable(t: GenUiBlock.Table): GenUiBlock.Table? {
        val headers = t.headers.map { it.trim() }.take(MAX_TABLE_COLS)
        if (headers.isEmpty() || headers.all { it.isEmpty() }) return null
        val cols = headers.size
        val rows = t.rows.asSequence()
            .map { row -> row.map { it.trim() }.take(cols) }
            .map { row -> if (row.size < cols) row + List(cols - row.size) { "" } else row }
            .filter { row -> row.any { it.isNotEmpty() } }
            .take(MAX_TABLE_ROWS)
            .toList()
        if (rows.isEmpty()) return null
        return t.copy(
            headers = headers,
            rows = rows,
            caption = t.caption?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_TEXT)
        )
    }
}
