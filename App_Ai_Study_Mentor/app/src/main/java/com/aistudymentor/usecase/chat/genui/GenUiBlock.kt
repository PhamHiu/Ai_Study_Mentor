package com.aistudymentor.usecase.chat.genui

/**
 * Generative UI — mô hình dữ liệu câu trả lời có cấu trúc (Phase 1).
 *
 * AI trả về một [GenUiResponse] gồm danh sách [GenUiBlock] (whitelist). Android chỉ DỰNG các block
 * đã biết bằng view gốc an toàn — KHÔNG bao giờ chạy code/HTML/JS từ nội dung AI. Loại block lạ ⇒
 * [GenUiBlock.Unsupported] (renderer bỏ qua, không crash).
 *
 * Lát mỏng Phase 1 hỗ trợ: markdown · equation (LaTeX) · table · notice. Các block khác (code,
 * step_by_step, graph, image, chart, diagram…) bổ sung ở các bước sau.
 */
sealed interface GenUiBlock {
    /** Id ổn định để tái dựng / so khớp khi mở lại hội thoại. */
    val id: String

    /** Đoạn văn Markdown (Markwon render, hỗ trợ LaTeX inline). */
    data class Markdown(override val id: String, val text: String) : GenUiBlock

    /** Công thức toán LaTeX hiển thị nguyên khối. */
    data class Equation(override val id: String, val latex: String) : GenUiBlock

    /** Bảng (vd bảng so sánh): số ô mỗi dòng luôn bằng số cột sau khi validate. */
    data class Table(
        override val id: String,
        val headers: List<String>,
        val rows: List<List<String>>,
        val caption: String? = null
    ) : GenUiBlock

    /** Hộp lưu ý / mẹo / cảnh báo. */
    data class Notice(override val id: String, val style: NoticeStyle, val text: String) : GenUiBlock

    /**
     * Sơ đồ / flowchart viết bằng cú pháp Mermaid ([code]). App vẽ bằng WebView ĐÃ KHÓA an toàn
     * (không mạng, không truy cập tệp, không cầu nối JS, `securityLevel:'strict'`) — KHÔNG chạy code của AI.
     */
    data class Diagram(override val id: String, val code: String) : GenUiBlock

    /**
     * Đồ thị hàm số: [spec] là các dòng như `x: -5..5` và `y = <biểu thức>` (giống khối `<graph>` cũ).
     * App tự tính điểm trên máy bằng `FunctionPlotter` rồi vẽ bằng MPAndroidChart — 0 token, không gọi mạng.
     */
    data class Graph(override val id: String, val spec: String) : GenUiBlock

    /** Ảnh minh họa THẬT: [url] http(s) đã có sẵn (vd do model ảnh sinh ra); Coil tải hiển thị. */
    data class Image(override val id: String, val url: String, val caption: String? = null) : GenUiBlock

    /** Loại block AI trả về mà app chưa hỗ trợ ⇒ bỏ qua an toàn. */
    data class Unsupported(override val id: String, val rawType: String) : GenUiBlock
}

/** Kiểu hộp lưu ý; giá trị lạ ⇒ [INFO]. */
enum class NoticeStyle {
    INFO, WARNING, SUCCESS, TIP;

    companion object {
        fun from(raw: String?): NoticeStyle =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: INFO
    }
}

/** Câu hỏi gợi ý tiếp theo (bấm ⇒ gửi [prompt] như một tin nhắn mới). */
data class GenUiSuggestedQuestion(val label: String, val prompt: String)

/** Toàn bộ câu trả lời GenUI của một tin nhắn AI. */
data class GenUiResponse(
    val schemaVersion: Int,
    val blocks: List<GenUiBlock>,
    val suggestedQuestions: List<GenUiSuggestedQuestion>
) {
    companion object {
        /** Phiên bản schema hiện tại — tăng khi đổi cấu trúc để lưu/đọc lại đúng. */
        const val CURRENT_SCHEMA_VERSION = 1
    }
}
