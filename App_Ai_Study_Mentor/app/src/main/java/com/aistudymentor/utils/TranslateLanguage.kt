package com.aistudymentor.utils

/**
 * Ngôn ngữ của chức năng Dịch thuật. LUÔN có tiếng Việt ở một đầu: dịch từ ngôn ngữ [Lang] sang tiếng Việt hoặc ngược lại.
 * [ocr] = bộ đọc chữ trên máy (ML Kit) cho hệ chữ của ngôn ngữ; `NONE` ⇒ ML Kit chưa đọc được (Nga, Thái…) nên đưa ảnh cho AI nhìn.
 */
enum class TranslateLanguage(
    /** Mã ML Kit Translate / BCP-47. */
    val code: String,
    /** Tên tiếng Việt hiển thị. */
    val viName: String,
    /** Tên gốc của ngôn ngữ. */
    val nativeName: String,
    /** Tên tiếng Anh đưa vào lệnh gửi AI. */
    val aiName: String,
    val ocr: Ocr
) {
    VIETNAMESE("vi", "Tiếng Việt", "Tiếng Việt", "Vietnamese", Ocr.LATIN),
    ENGLISH("en", "Tiếng Anh", "English", "English", Ocr.LATIN),
    CHINESE("zh", "Tiếng Trung", "中文", "Simplified Chinese", Ocr.CHINESE),
    JAPANESE("ja", "Tiếng Nhật", "日本語", "Japanese", Ocr.JAPANESE),
    KOREAN("ko", "Tiếng Hàn", "한국어", "Korean", Ocr.KOREAN),
    GERMAN("de", "Tiếng Đức", "Deutsch", "German", Ocr.LATIN),
    FRENCH("fr", "Tiếng Pháp", "Français", "French", Ocr.LATIN),
    SPANISH("es", "Tiếng Tây Ban Nha", "Español", "Spanish", Ocr.LATIN),
    ITALIAN("it", "Tiếng Ý", "Italiano", "Italian", Ocr.LATIN),
    PORTUGUESE("pt", "Tiếng Bồ Đào Nha", "Português", "Portuguese", Ocr.LATIN),
    INDONESIAN("id", "Tiếng Indonesia", "Bahasa Indonesia", "Indonesian", Ocr.LATIN),
    RUSSIAN("ru", "Tiếng Nga", "Русский", "Russian", Ocr.NONE),
    THAI("th", "Tiếng Thái", "ไทย", "Thai", Ocr.NONE);

    enum class Ocr { LATIN, CHINESE, JAPANESE, KOREAN, NONE }

    companion object {
        /** Các ngôn ngữ để chọn ở đầu "ngoại ngữ" (không gồm tiếng Việt). */
        val FOREIGN: List<TranslateLanguage> = entries.filter { it != VIETNAMESE }

        fun fromCode(code: String?): TranslateLanguage = entries.firstOrNull { it.code == code } ?: ENGLISH
    }
}
