package com.aistudymentor.ui.profile

import android.widget.CompoundButton
import androidx.fragment.app.Fragment
import com.aistudymentor.R
import com.aistudymentor.utils.showToast

/** Cho thấy công tắc vừa bật rồi mới gạt về tắt. */
private const val RESET_DELAY_MS = 300L

/**
 * Công tắc của chức năng chưa làm (giao diện tối, 2FA): bấm bật được nhưng báo "đang trong chế độ phát triển" rồi tự gạt về tắt.
 */
fun Fragment.setupInDevelopmentSwitch(switch: CompoundButton) {
    switch.isChecked = false
    switch.isEnabled = true
    switch.setOnCheckedChangeListener { button, checked ->
        if (!checked) return@setOnCheckedChangeListener
        showToast(getString(R.string.feature_in_development))
        button.postDelayed({ if (view != null) button.isChecked = false }, RESET_DELAY_MS)
    }
}
