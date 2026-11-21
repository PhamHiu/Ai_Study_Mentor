package com.aistudymentor.ui.game

import android.content.Context
import android.content.res.ColorStateList
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.widget.TextViewCompat
import com.aistudymentor.R
import com.aistudymentor.data.remote.dto.game.CreateGameRequestDto
import com.aistudymentor.utils.AppConstants.Difficulty
import com.aistudymentor.utils.AppConstants.QuestionType
import com.google.android.material.button.MaterialButton
import kotlin.math.roundToLong

/**
 * Hàm hiển thị dùng chung cho các màn nhóm Game (chỉ phục vụ UI — không chứa luật nghiệp vụ). Chủ: C.
 */
internal object GameUi {

    /** Điểm luôn là bội của 10 ⇒ hiển thị số nguyên ("90" thay vì "90.0"). */
    fun points(value: Double): String {
        val rounded = value.roundToLong()
        return if (kotlin.math.abs(value - rounded) < 0.001) rounded.toString() else String.format("%.1f", value)
    }

    fun difficultyLabel(context: Context, difficulty: String): String = context.getString(
        when (difficulty) {
            Difficulty.EASY -> R.string.game_difficulty_easy
            Difficulty.MEDIUM -> R.string.game_difficulty_medium
            Difficulty.HARD -> R.string.game_difficulty_hard
            else -> R.string.game_difficulty_mixed
        }
    )

    fun typeLabel(context: Context, type: String): String = context.getString(
        when (type) {
            QuestionType.MULTIPLE_CHOICE -> R.string.game_type_multiple_choice
            QuestionType.FILL_BLANK -> R.string.game_type_fill_blank
            QuestionType.SHORT_ANSWER -> R.string.game_type_short_answer
            CreateGameRequestDto.TYPE_MIXED -> R.string.game_type_mixed
            else -> R.string.game_type_mixed
        }
    )

    /** Cặp màu (nền nhạt, chữ đậm) theo độ khó / thứ tự màn: Dễ = xanh, Trung bình = vàng, Khó = hồng. */
    fun difficultyColors(difficulty: String): Pair<Int, Int> = when (difficulty) {
        Difficulty.EASY -> R.color.game_ok_soft to R.color.game_ok
        Difficulty.MEDIUM -> R.color.game_sun_soft to R.color.game_sun_strong
        Difficulty.HARD -> R.color.game_coral_soft to R.color.game_coral_strong
        else -> R.color.game_teal_soft to R.color.game_teal_strong
    }

    /** Màu 1 nút lựa chọn / ô câu trả lời: nền nhạt, viền + icon đậm. */
    data class OptionStyle(@ColorRes val fill: Int, @ColorRes val stroke: Int, @DrawableRes val icon: Int?)

    val OPTION_CORRECT = OptionStyle(R.color.game_ok_soft, R.color.game_ok, R.drawable.ic_game_check)
    val OPTION_WRONG = OptionStyle(R.color.game_bad_soft, R.color.game_bad, R.drawable.ic_game_close)
    val OPTION_PICKED = OptionStyle(R.color.game_teal_soft, R.color.game_teal, null)

    /**
     * Tô nút lựa chọn (Widget.Game.Option) — dùng chung màn làm bài và màn Kết quả để 2 màn luôn giống nhau.
     * `style = null` ⇒ nút thường: nền trong suốt, viền xám, không icon.
     */
    fun styleOption(button: MaterialButton, style: OptionStyle?) {
        val context = button.context
        button.backgroundTintList = ColorStateList.valueOf(
            if (style != null) color(context, style.fill) else android.graphics.Color.TRANSPARENT
        )
        button.strokeColor = ColorStateList.valueOf(color(context, style?.stroke ?: R.color.game_line))
        if (style?.icon != null) {
            button.setIconResource(style.icon)
            button.iconGravity = MaterialButton.ICON_GRAVITY_END
            button.iconTint = ColorStateList.valueOf(color(context, style.stroke))
        } else {
            button.icon = null
        }
    }

    /** Biến TextView thành nhãn bo tròn (tag) với màu nền / chữ và icon đầu (tùy chọn). */
    fun styleTag(view: TextView, @ColorRes background: Int, @ColorRes foreground: Int, @DrawableRes icon: Int? = null) {
        val context = view.context
        val fg = com.aistudymentor.utils.ThemeColors.getColor(context, foreground)
        view.setBackgroundResource(R.drawable.bg_game_pill)
        view.backgroundTintList = ColorStateList.valueOf(com.aistudymentor.utils.ThemeColors.getColor(context, background))
        view.setTextColor(fg)
        val density = context.resources.displayMetrics.density
        val drawable = icon?.let { ContextCompat.getDrawable(context, it)?.mutate() }?.apply {
            val size = (14 * density).toInt()
            setBounds(0, 0, size, size)
        }
        view.compoundDrawablePadding = (4 * density).toInt()
        view.setCompoundDrawablesRelative(drawable, null, null, null)
        TextViewCompat.setCompoundDrawableTintList(view, ColorStateList.valueOf(fg))
    }

    fun color(context: Context, @ColorRes id: Int): Int = com.aistudymentor.utils.ThemeColors.getColor(context, id)

    /** Giây ⇒ "hh:mm:ss" nếu >= 1 giờ, hoặc "mm:ss" nếu < 1 giờ. */
    fun clock(seconds: Long): String {
        val s = seconds.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%02d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
    }

    /** Giây ⇒ "X giờ Y phút", "X phút Y giây", hoặc "X giây". */
    fun formatDuration(seconds: Long): String {
        val s = seconds.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return when {
            h > 0 -> if (m > 0) "$h giờ $m phút" else "$h giờ"
            m > 0 -> "$m phút $sec giây"
            else -> "$sec giây"
        }
    }
}
