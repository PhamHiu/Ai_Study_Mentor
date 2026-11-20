package com.aistudymentor.utils

/**
 * Nhận ra câu học sinh nhờ TẠO ẢNH ("vẽ cho em bức tranh con mèo", "tạo ảnh minh họa quang hợp").
 * Chỉ bắt mẫu rõ ràng ở ĐẦU câu: động từ "tạo / vẽ" (có dấu) + đối tượng "ảnh / tranh", để câu hỏi bình thường như
 * "Bài thơ viết về anh bộ đội" hay "Cấu tạo hình học" không bị gửi nhầm sang model tạo ảnh.
 * "vẽ đồ thị", "vẽ hình tam giác" cũng không tính (đã có đồ thị / sơ đồ riêng).
 */
object ImageRequestDetector {

    private val REQUEST = Regex(
        "^(?:(?:hãy|làm ơn)\\s+)?(?:(?:cho|giúp)\\s+(?:tôi|em|mình|tớ)\\s+)?" +
            "(?:tạo|vẽ)\\s+(?:(?:cho|giúp)\\s+(?:tôi|em|mình|tớ)\\s+)?(?:một\\s+|1\\s+)?" +
            "(?:bức\\s+|tấm\\s+)?(?:hình\\s+ảnh|ảnh|tranh)(?:\\s|$|[,.:!?])"
    )

    /** Nội dung để sinh ảnh nếu [content] là yêu cầu tạo ảnh; ngược lại `null`. */
    fun promptOf(content: String): String? {
        val text = content.trim()
        if (text.isBlank()) return null
        val normalized = java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFC)
        return if (REQUEST.containsMatchIn(normalized)) text else null
    }
}
