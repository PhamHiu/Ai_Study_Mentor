package com.aistudymentor.ui.auth

import android.content.res.ColorStateList
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.TextViewCompat
import com.aistudymentor.R
import com.aistudymentor.databinding.ViewPasswordMeterBinding
import com.aistudymentor.utils.PasswordValidator

/**
 * Vẽ thanh độ mạnh mật khẩu (F42) giống prototype v4.3 `pwMeterAuth`:
 * vạch đạt màu teal; nhãn mức ≤ 1 tiêu chí đỏ · 2 cam · 3 vàng · 4 xanh (chỉ hiện khi đã gõ);
 * tiêu chí đạt hiện dấu ✓ màu teal. Chỉ hiển thị, không có nghiệp vụ.
 */
internal fun ViewPasswordMeterBinding.render(strength: PasswordValidator.Strength, typed: Boolean = true) {
    val ctx = root.context
    val labelColorRes = when {
        strength.score <= 1 -> R.color.bad
        strength.score == 2 -> R.color.warn
        strength.score == 3 -> R.color.sun
        else -> R.color.ok
    }
    val active = ContextCompat.getColor(ctx, R.color.au_teal)
    val idle = ContextCompat.getColor(ctx, R.color.au_track)
    listOf(bar1, bar2, bar3, bar4).forEachIndexed { i, bar ->
        bar.backgroundTintList = ColorStateList.valueOf(if (i < strength.score) active else idle)
    }

    tvStrength.text = if (typed) ctx.getString(STRENGTH_LABELS[strength.score]) else ""
    tvStrength.setTextColor(ContextCompat.getColor(ctx, labelColorRes))

    val ok = ContextCompat.getColor(ctx, R.color.au_teal)
    val off = ContextCompat.getColor(ctx, R.color.au_ph)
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
