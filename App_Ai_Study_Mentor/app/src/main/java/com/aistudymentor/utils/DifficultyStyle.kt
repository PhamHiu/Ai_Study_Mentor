package com.aistudymentor.utils

import android.graphics.Color
import android.graphics.drawable.GradientDrawable

/**
 * Màu theo độ khó dùng chung cho ô chọn độ khó (hộp Luyện tập) và thẻ "Độ khó" trên tin nhắn AI:
 * Dễ = xanh lá · Trung bình = vàng · Khó = đỏ. Nhận mã chuẩn ([AppConstants.Difficulty]) hoặc nhãn tiếng Việt.
 */
object DifficultyStyle {

    data class Palette(val text: Int, val fill: Int, val stroke: Int)

    private val EASY = Palette(Pal.OK, Pal.OK_SOFT, Pal.OK)
    private val MEDIUM = Palette(Pal.SUN_STRONG, Pal.SUN_SOFT, Color.parseColor("#F5B301"))
    private val HARD = Palette(Pal.CORAL_STRONG, Pal.CORAL_SOFT, Color.parseColor("#F43F5E"))

    /** Tên khác (vd "Trung bình", "Khó", "Hỗn hợp") đều được nhận; không rõ ⇒ coi như Trung bình. */
    fun paletteFor(difficulty: String?): Palette {
        val key = difficulty.orEmpty().trim().lowercase()
        return when {
            key == AppConstants.Difficulty.EASY.lowercase() || key == "dễ" || key == "de" -> EASY
            key == AppConstants.Difficulty.HARD.lowercase() || key == "khó" || key == "kho" -> HARD
            else -> MEDIUM
        }
    }

    /** Nền bo góc: [filled] = ô đang chọn (viền đậm), ngược lại chỉ nhạt hơn để vẫn nhìn ra màu. */
    fun background(difficulty: String?, density: Float, radiusDp: Float, selected: Boolean): GradientDrawable {
        val p = paletteFor(difficulty)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * density
            setColor(if (selected) p.fill else Color.TRANSPARENT)
            setStroke(((if (selected) 1.5f else 1f) * density).toInt(), if (selected) p.stroke else Pal.LINE)
        }
    }

    /** Nền viên thuốc cho thẻ "Độ khó: …" trên tin nhắn AI. */
    fun pillBackground(difficulty: String?, density: Float): GradientDrawable {
        val p = paletteFor(difficulty)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f * density
            setColor(p.fill)
        }
    }
}
