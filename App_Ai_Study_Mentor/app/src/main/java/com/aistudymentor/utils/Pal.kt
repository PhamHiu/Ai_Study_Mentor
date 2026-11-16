package com.aistudymentor.utils

import android.graphics.Color

/**
 * Bảng màu SÁNG cho code Kotlin (khớp `res/values/colors.xml` bản sáng + `colors_chat.xml`). App cố định giao diện sáng
 * (`AiStudyMentorApp` tắt chế độ tối), nên dùng hằng số cho GradientDrawable / TextView tạo bằng code.
 */
object Pal {
    val BG = Color.parseColor("#F5FAF9")
    val SURFACE = Color.parseColor("#FFFFFF")
    val SURFACE_2 = Color.parseColor("#EEF6F4")
    val SURFACE_3 = Color.parseColor("#E3EFEC")
    val LINE = Color.parseColor("#D7E7E3")
    val INK = Color.parseColor("#0F2E2B")
    val INK_2 = Color.parseColor("#47645F")
    val INK_3 = Color.parseColor("#7D9792")
    val TEAL = Color.parseColor("#0D9488")
    val TEAL_STRONG = Color.parseColor("#0B7A70")
    val TEAL_SOFT = Color.parseColor("#D3F1EC")
    val ON_TEAL = Color.parseColor("#FFFFFF")
    val CORAL = Color.parseColor("#FB7185")
    val CORAL_STRONG = Color.parseColor("#E11D48")
    val CORAL_SOFT = Color.parseColor("#FFE4E8")
    val SUN = Color.parseColor("#FBBF24")
    val SUN_STRONG = Color.parseColor("#B45309")
    val SUN_SOFT = Color.parseColor("#FEF3C7")
    val OK = Color.parseColor("#15803D")
    val OK_SOFT = Color.parseColor("#DCFCE7")
    val BAD = Color.parseColor("#DC2626")
    val BAD_SOFT = Color.parseColor("#FEE2E2")
    val CHAT_BLUE = Color.parseColor("#0369A1")
    val CHAT_BLUE_SOFT = Color.parseColor("#E0F2FE")
    val WHITE = Color.WHITE
}
