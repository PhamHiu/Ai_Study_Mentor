package com.aistudymentor.ui.history

import android.content.Context
import android.os.Bundle
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.aistudymentor.R
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.DateUtils
import android.graphics.drawable.GradientDrawable
import android.widget.TextView
import androidx.core.content.ContextCompat
import java.time.format.DateTimeFormatter

internal fun Context.historySubjectLabel(code: String?): String = when (code?.trim()) {
    AppConstants.Subject.MATH -> getString(R.string.subject_math)
    AppConstants.Subject.PHYSICS -> getString(R.string.subject_physics)
    AppConstants.Subject.CHEMISTRY -> getString(R.string.subject_chemistry)
    AppConstants.Subject.BIOLOGY -> getString(R.string.subject_biology)
    AppConstants.Subject.LITERATURE -> getString(R.string.subject_literature)
    AppConstants.Subject.ENGLISH -> getString(R.string.subject_english)
    AppConstants.Subject.HISTORY -> getString(R.string.subject_history)
    AppConstants.Subject.GEOGRAPHY -> getString(R.string.subject_geography)
    AppConstants.Subject.CIVICS -> getString(R.string.history_subject_civics_short)
    AppConstants.Subject.INFORMATICS -> getString(R.string.subject_informatics)
    AppConstants.Subject.TECHNOLOGY -> getString(R.string.subject_technology)
    AppConstants.Subject.OTHER -> getString(R.string.history_subject_other_short)
    null, "" -> getString(R.string.history_unknown_subject)
    else -> code
}

/** Palette và ký hiệu .ico.sm của prototype; môn mới dùng ký tự đầu của tên thật. */
internal fun TextView.bindHistorySubject(code: String?) {
    val key = code.orEmpty().trim()
    val label = context.historySubjectLabel(key)
    val (backgroundColor, foregroundColor) = when (key) {
        AppConstants.Subject.PHYSICS, AppConstants.Subject.INFORMATICS -> R.color.history_info_soft to R.color.history_info
        AppConstants.Subject.CHEMISTRY -> R.color.coral_soft to R.color.coral_strong
        AppConstants.Subject.ENGLISH -> R.color.sun_soft to R.color.sun_strong
        AppConstants.Subject.LITERATURE, AppConstants.Subject.BIOLOGY -> R.color.ok_soft to R.color.ok
        else -> R.color.teal_soft to R.color.teal_strong
    }
    text = when (key) {
        AppConstants.Subject.MATH -> "T"
        AppConstants.Subject.PHYSICS -> "L"
        AppConstants.Subject.CHEMISTRY -> "H"
        AppConstants.Subject.ENGLISH -> "A"
        AppConstants.Subject.LITERATURE -> "V"
        AppConstants.Subject.BIOLOGY -> "S"
        AppConstants.Subject.HISTORY -> "Sử"
        AppConstants.Subject.INFORMATICS -> "Tin"
        AppConstants.Subject.GEOGRAPHY -> "Đ"
        AppConstants.Subject.CIVICS -> "GD"
        AppConstants.Subject.TECHNOLOGY -> "CN"
        "" -> "?"
        else -> label.take(1).uppercase(java.util.Locale.forLanguageTag("vi"))
    }
    setTextColor(com.aistudymentor.utils.ThemeColors.getColor(context, foregroundColor))
    background = GradientDrawable().apply {
        cornerRadius = 10 * resources.displayMetrics.density
        setColor(com.aistudymentor.utils.ThemeColors.getColor(context, backgroundColor))
    }
}

internal fun Context.historyDateLabel(iso: String): String {
    val date = DateUtils.toVnDate(DateUtils.parseIso(iso))
    val today = DateUtils.toVnDate(System.currentTimeMillis())
    return when (date) {
        today -> getString(R.string.history_today)
        today.minusDays(1) -> getString(R.string.history_yesterday)
        else -> date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
    }
}

internal fun Fragment.openHistoryConversation(localId: Long, messageUid: String = "") {
    findNavController().navigate(R.id.conversationReviewFragment, Bundle().apply {
        putLong(AppConstants.NavArgs.CONVERSATION_LOCAL_ID, localId)
        putString("messageUid", messageUid)
    })
}

/** MainActivity đã xử lý top/left/right; màn con ẩn BottomNav tự chừa đáy cho system bar. */
internal fun android.view.View.applyHistoryBottomInset() {
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        view.updatePadding(bottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom)
        insets
    }
    ViewCompat.requestApplyInsets(this)
}
