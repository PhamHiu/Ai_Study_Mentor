package com.aistudymentor.utils.mermaid

/**
 * Đọc khối `<diagram>…</diagram>` AI trả về (cú pháp Mermaid) để app vẽ bằng WebView đã khóa an toàn.
 * Dùng thẻ `<diagram>` thay vì ```` ```mermaid ```` vì pipeline làm sạch của app xóa mọi dấu ```` ` ```` nhưng giữ `< >`
 * — giống cách [com.aistudymentor.utils.mathplot.FunctionPlotter] xử lý `<graph>`.
 *
 * Chỉ BÓC và LÀM SẠCH chuỗi — KHÔNG chạy, không diễn giải nội dung. Việc vẽ do Mermaid trong WebView lo
 * (WebView bị chặn mạng/tệp/cầu nối JS, `securityLevel: 'strict'`).
 */
object DiagramBlock {

    const val MAX_LEN = 2000

    private val BLOCK = Regex("<diagram>\\s*(.*?)</diagram>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

    /** Khối sơ đồ đầu tiên trong [markdown] (đã làm sạch), hoặc `null` nếu không có / rỗng. */
    fun extractDiagramBlock(markdown: String): String? =
        BLOCK.find(markdown)?.groupValues?.get(1)?.let { sanitize(it) }?.takeIf { it.isNotBlank() }

    /** Phần văn bản còn lại sau khi bỏ mọi khối sơ đồ (để hiện chữ bình thường). */
    fun stripDiagramBlocks(markdown: String): String =
        BLOCK.replace(markdown, "").trim()

    /**
     * Làm sạch mã Mermaid: bỏ fence ```` ``` ```` lỡ dính, loại ký tự điều khiển (trừ xuống dòng/tab),
     * giới hạn độ dài. Không đổi cú pháp Mermaid còn lại.
     */
    fun sanitize(raw: String): String {
        var s = raw.trim()
        // Bỏ code fence nếu AI lỡ bọc: ```mermaid … ``` hoặc ``` … ```
        if (s.startsWith("```")) {
            s = s.removePrefix("```").substringAfter('\n', s).trim()
            s = s.removeSuffix("```").trim()
        }
        s = s.replace("```mermaid", "").replace("```", "").trim()
        // Loại ký tự điều khiển (giữ \n và \t) để không phá WebView.
        s = s.filter { it == '\n' || it == '\t' || !it.isISOControl() }
        return s.take(MAX_LEN).trim()
    }
}
