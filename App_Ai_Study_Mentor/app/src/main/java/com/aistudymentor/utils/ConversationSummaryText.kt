package com.aistudymentor.utils

/** Đọc phần văn bản của summary B; không sửa vector/cờ khóa tên đã lưu trong Room. */
object ConversationSummaryText {
    private const val EMBED_PREFIX = "<!--AISM_EMBED:"
    private const val SUFFIX = "-->"

    fun unpack(rawSummary: String): String {
        val text = ConversationTopic.stripTitleLock(rawSummary).trim()
        if (!text.startsWith(EMBED_PREFIX)) return text
        val end = text.indexOf(SUFFIX, EMBED_PREFIX.length)
        // Metadata hỏng/thiếu dấu đóng không phải nội dung để đưa lên giao diện.
        return if (end < 0) "" else text.substring(end + SUFFIX.length).trim()
    }
}
