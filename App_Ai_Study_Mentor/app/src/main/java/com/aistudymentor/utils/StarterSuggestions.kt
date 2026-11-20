package com.aistudymentor.utils

/**
 * Gợi ý câu hỏi ở màn bắt đầu hội thoại — chọn theo môn người học quan tâm (hồ sơ) và chủ đề đã hỏi gần đây,
 * xoay vòng theo ngày để mỗi lần mở không giống nhau. Thay cho 2 câu mẫu cố định ("lá cây", "used to") trước đây.
 */
object StarterSuggestions {

    private val POOL: Map<String, List<String>> = mapOf(
        AppConstants.Subject.MATH to listOf(
            "Định lý Viète là gì và dùng khi nào?", "Cách giải bất phương trình bậc nhất một ẩn", "Phân biệt hàm số đồng biến và nghịch biến"
        ),
        AppConstants.Subject.PHYSICS to listOf(
            "Phân biệt vận tốc và tốc độ", "Định luật II Newton áp dụng thế nào?", "Vì sao vật nổi hay chìm trong nước?"
        ),
        AppConstants.Subject.CHEMISTRY to listOf(
            "Cách cân bằng phương trình hóa học", "Phân biệt axit và bazơ", "Liên kết ion khác liên kết cộng hóa trị thế nào?"
        ),
        AppConstants.Subject.BIOLOGY to listOf(
            "Quang hợp diễn ra như thế nào?", "Phân biệt nguyên phân và giảm phân", "ADN và ARN khác nhau ở điểm nào?"
        ),
        AppConstants.Subject.LITERATURE to listOf(
            "Phân tích nhân vật trong một tác phẩm em đang học", "Cách viết đoạn văn nghị luận xã hội", "Biện pháp tu từ nào hay gặp trong thơ?"
        ),
        AppConstants.Subject.ENGLISH to listOf(
            "Cách dùng \"used to\" và \"be used to\"", "Phân biệt thì hiện tại hoàn thành và quá khứ đơn", "Khi nào dùng câu điều kiện loại 2?"
        ),
        AppConstants.Subject.HISTORY to listOf(
            "Tóm tắt ý nghĩa chiến dịch Điện Biên Phủ", "Nguyên nhân dẫn đến Cách mạng tháng Tám 1945", "Vì sao Nhà Nguyễn thất bại trước thực dân Pháp?"
        ),
        AppConstants.Subject.GEOGRAPHY to listOf(
            "Đặc điểm khí hậu nhiệt đới gió mùa của Việt Nam", "Vì sao có hiện tượng mùa trên Trái Đất?", "Phân biệt thời tiết và khí hậu"
        ),
        AppConstants.Subject.CIVICS to listOf(
            "Quyền và nghĩa vụ cơ bản của công dân", "Thế nào là tiêu dùng thông minh?", "Phân biệt vi phạm hành chính và vi phạm hình sự"
        ),
        AppConstants.Subject.INFORMATICS to listOf(
            "Thuật toán sắp xếp nổi bọt hoạt động ra sao?", "Phân biệt biến và hằng trong lập trình", "Cơ sở dữ liệu quan hệ là gì?"
        ),
        AppConstants.Subject.TECHNOLOGY to listOf(
            "Nguyên lý hoạt động của động cơ đốt trong", "Quy trình thiết kế một sản phẩm kỹ thuật", "An toàn khi sử dụng điện trong gia đình"
        )
    )

    /**
     * Tối đa 2 gợi ý: (1) ôn lại chủ đề gần nhất nếu có, (2) câu theo môn quan tâm (xoay theo [dayOfYear]);
     * chưa có hồ sơ thì xoay giữa các môn phổ thông.
     */
    fun pick(subjects: List<String>, recentTitles: List<String>, dayOfYear: Int): List<String> {
        val out = mutableListOf<String>()
        recentTitles.firstOrNull { it.isNotBlank() && !ConversationTopic.isPlaceholderTitle(it) }?.let {
            out += "Tóm tắt nhanh kiến thức về $it"
        }
        val codes = subjects.map { it.uppercase() }.filter { POOL.containsKey(it) }.ifEmpty { POOL.keys.toList() }
        var i = 0
        while (out.size < 2 && i < codes.size * 3) {
            val code = codes[(dayOfYear + i) % codes.size]
            val list = POOL.getValue(code)
            val q = list[(dayOfYear / codes.size + i) % list.size]
            if (q !in out) out += q
            i++
        }
        return out.take(2)
    }
}
