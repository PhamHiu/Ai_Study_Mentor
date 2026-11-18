package com.aistudymentor.ui.auth

import android.content.res.ColorStateList
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.TextViewCompat
import com.aistudymentor.R
import com.aistudymentor.databinding.ViewPasswordMeterBinding
import com.aistudymentor.utils.PasswordValidator

/**
 * Vẽ thanh độ mạnh mật khẩu (F42) giống prototype `pwMeterHtml`:
 * ≤ 1 tiêu chí đỏ · 2 cam · 3 vàng · 4 xanh; tiêu chí đạt hiện dấu ✓ màu xanh. Chỉ hiển thị, không có nghiệp vụ.
 */
internal fun ViewPasswordMeterBinding.render(strength: PasswordValidator.Strength) {
    val ctx = root.context
    val colorRes = when {
        strength.score <= 1 -> R.color.bad
        strength.score == 2 -> R.color.warn
        strength.score == 3 -> R.color.sun
        else -> R.color.ok
    }
    val active = com.aistudymentor.utils.ThemeColors.getColor(ctx, colorRes)
    val idle = com.aistudymentor.utils.ThemeColors.getColor(ctx, R.color.surface_3)
    listOf(bar1, bar2, bar3, bar4).forEachIndexed { i, bar ->
        bar.backgroundTintList = ColorStateList.valueOf(if (i < strength.score) active else idle)
    }

    tvStrength.text = ctx.getString(STRENGTH_LABELS[strength.score])
    tvStrength.setTextColor(active)

    val ok = com.aistudymentor.utils.ThemeColors.getColor(ctx, R.color.ok)
    val off = com.aistudymentor.utils.ThemeColors.getColor(ctx, R.color.ink_3)
    listOf(tvRuleLength, tvRuleUpper, tvRuleDigit, tvRuleSpecial).zip(strength.criteria).forEach { (tv, passed) ->
        tv.setRule(passed, if (passed) ok else off)
    }
}

private fun TextView.setRule(passed: Boolean, color: Int) {
    setTextColor(color)
    setCompoundDrawablesRelativeWithIntrinsicBounds(if (passed) R.drawable.ic_check_sm else R.drawable.ic_minus_sm, 0, 0, 0)
    TextViewCompat.setCompoundDrawableTintList(this, ColorStateList.valueOf(color))
}

private val STRENGTH_LABELS = listOf(
    R.string.password_strength_0, R.string.password_strength_1, R.string.password_strength_2,
    R.string.password_strength_3, R.string.password_strength_4
)
