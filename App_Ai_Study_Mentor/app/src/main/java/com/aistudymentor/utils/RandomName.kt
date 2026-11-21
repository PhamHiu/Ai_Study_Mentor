package com.aistudymentor.utils

import kotlin.random.Random

/**
 * Tên hiển thị ngẫu nhiên ngắn gọn cho người dùng chưa đặt tên (Home). Hàm thuần — không giữ trạng thái.
 *
 * Dạng phụ âm–nguyên âm–phụ âm–nguyên âm–phụ âm cuối (vd "Lumin", "Kaber", "Tobin"): đúng [LENGTH] chữ cái,
 * dễ đọc, không dấu; chữ đầu viết hoa. Phụ âm cuối chỉ lấy âm êm (n, m, l, r) để tên nghe tự nhiên.
 */
object RandomName {
    const val LENGTH = 5

    private const val CONSONANTS = "bdghklmnprstv"
    private const val VOWELS = "aeiou"
    private const val ENDINGS = "nmlr"

    fun generate(random: Random = Random.Default): String {
        val name = buildString {
            append(CONSONANTS.random(random))
            append(VOWELS.random(random))
            append(CONSONANTS.random(random))
            append(VOWELS.random(random))
            append(ENDINGS.random(random))
        }
        return name.replaceFirstChar { it.uppercaseChar() }
    }
}
