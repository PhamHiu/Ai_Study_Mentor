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

internal fun Context.historySubjectLabel(code: String?): String = when (code) {
    AppConstants.Subject.MATH -> getString(R.string.subject_math)
    AppConstants.Subject.PHYSICS -> getString(R.string.subject_physics)
    AppConstants.Subject.CHEMISTRY -> getString(R.string.subject_chemistry)
    AppConstants.Subject.BIOLOGY -> getString(R.string.subject_biology)
    AppConstants.Subject.LITERATURE -> getString(R.string.subject_literature)
    AppConstants.Subject.ENGLISH -> getString(R.string.subject_english)
    AppConstants.Subject.HISTORY -> getString(R.string.subject_history)
    AppConstants.Subject.GEOGRAPHY -> getString(R.string.subject_geography)
    null -> getString(R.string.history_unknown_subject)
    else -> code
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
