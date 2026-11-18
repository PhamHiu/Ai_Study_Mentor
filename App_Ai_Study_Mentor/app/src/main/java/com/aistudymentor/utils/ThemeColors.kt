package com.aistudymentor.utils

import android.content.Context
import android.graphics.Color
import androidx.annotation.ColorInt
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import com.aistudymentor.R
import java.util.Locale

/** Chỉ tầng UI dùng: giải palette từ theme của View/Activity, không từ ApplicationContext. */
object ThemeColors {
    @ColorInt
    fun shimmerColor(context: Context): Int = resolve(context, R.attr.mentor_chat_shimmer, 0xFFCCFBF1.toInt())

    @ColorInt
    fun getColor(context: Context, @ColorRes id: Int): Int {
        val attr = when (id) {
            R.color.bg -> R.attr.mentor_bg
            R.color.surface -> R.attr.mentor_surface
            R.color.surface_2 -> R.attr.mentor_surface_2
            R.color.surface_3 -> R.attr.mentor_surface_3
            R.color.line -> R.attr.mentor_line
            R.color.ink -> R.attr.mentor_ink
            R.color.ink_2 -> R.attr.mentor_ink_2
            R.color.ink_3 -> R.attr.mentor_ink_3
            R.color.teal -> R.attr.mentor_teal
            R.color.teal_strong -> R.attr.mentor_teal_strong
            R.color.teal_soft -> R.attr.mentor_teal_soft
            R.color.on_teal -> R.attr.mentor_on_teal
            R.color.history_info -> R.attr.mentor_history_info
            R.color.history_info_soft -> R.attr.mentor_history_info_soft
            R.color.d_avatar_ink -> R.attr.mentor_d_avatar_ink
            R.color.game_teal -> R.attr.mentor_teal
            R.color.game_teal_strong -> R.attr.mentor_teal_strong
            R.color.game_teal_soft -> R.attr.mentor_teal_soft
            R.color.game_on_teal -> R.attr.mentor_on_teal
            R.color.game_line -> R.attr.mentor_line
            R.color.game_surface_2 -> R.attr.mentor_surface_2
            else -> return ContextCompat.getColor(context, id)
        }
        return resolve(context, attr, ContextCompat.getColor(context, id))
    }

    /** Giữ màu mặc định của Chat/Practice cũ; các màu trạng thái/brand ngoài palette không đổi. */
    @ColorInt
    fun parseColor(context: Context, value: String): Int {
        val attr = when (value.uppercase(Locale.ROOT)) {
            "#162926" -> R.attr.mentor_chat_surface_2
            "#123E39" -> R.attr.mentor_chat_accent_soft
            "#2DD4BF" -> R.attr.mentor_chat_accent
            "#11201E" -> R.attr.mentor_chat_surface
            "#25413D" -> R.attr.mentor_chat_outline
            "#99E3DA" -> R.attr.mentor_legacy_99e3da
            "#99F6E4" -> R.attr.mentor_legacy_99f6e4
            "#1A2DD4BF" -> R.attr.mentor_legacy_1a2dd4bf
            "#002DD4BF" -> R.attr.mentor_legacy_002dd4bf
            "#552DD4BF" -> R.attr.mentor_legacy_552dd4bf
            "#5EEAD4" -> R.attr.mentor_chat_accent_strong
            "#152B27" -> R.attr.mentor_legacy_152b27
            "#14B8A6" -> R.attr.mentor_legacy_14b8a6
            "#0B7A70" -> R.attr.mentor_legacy_0b7a70
            "#E2F1EE" -> R.attr.mentor_chat_ink
            "#A2BCB7" -> R.attr.mentor_chat_ink_secondary
            "#6F8C87" -> R.attr.mentor_chat_ink_muted
            "#04201D" -> R.attr.mentor_chat_on_accent
            "#262DD4BF" -> R.attr.mentor_legacy_262dd4bf
            "#0F2E2B" -> R.attr.mentor_legacy_0f2e2b
            "#1D3430" -> R.attr.mentor_chat_surface_3
            "#6B8580" -> R.attr.mentor_legacy_6b8580
            "#0A1514" -> R.attr.mentor_chat_bg
            "#091815" -> R.attr.mentor_legacy_091815
            "#A0B0AD" -> R.attr.mentor_legacy_a0b0ad
            "#16302B" -> R.attr.mentor_legacy_16302b
            "#7FA39C" -> R.attr.mentor_legacy_7fa39c
            "#9BB8B2" -> R.attr.mentor_legacy_9bb8b2
            "#5E7E78" -> R.attr.mentor_legacy_5e7e78
            "#04231F" -> R.attr.mentor_legacy_04231f
            "#6B8A84" -> R.attr.mentor_legacy_6b8a84
            "#8FB3AC" -> R.attr.mentor_legacy_8fb3ac
            "#0B1D1A" -> R.attr.mentor_legacy_0b1d1a
            "#183530" -> R.attr.mentor_legacy_183530
            "#284943" -> R.attr.mentor_legacy_284943
            "#112925" -> R.attr.mentor_legacy_112925
            "#0E2420" -> R.attr.mentor_legacy_0e2420
            "#0D9488" -> R.attr.mentor_legacy_0d9488
            else -> return Color.parseColor(value)
        }
        return resolve(context, attr, Color.parseColor(value))
    }

    @ColorInt
    private fun resolve(context: Context, attr: Int, @ColorInt fallback: Int): Int {
        val attributes = context.obtainStyledAttributes(intArrayOf(attr))
        return try { attributes.getColor(0, fallback) } finally { attributes.recycle() }
    }
}
