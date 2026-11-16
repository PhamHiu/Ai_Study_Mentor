package com.aistudymentor.ui.history

import android.util.TypedValue
import androidx.fragment.app.Fragment
import io.noties.markwon.Markwon
import io.noties.markwon.ext.latex.JLatexMathPlugin
import io.noties.markwon.ext.tables.TablePlugin

/** Dùng thư viện đã có trong app; render Markdown, bảng và công thức block khi đọc lại offline. */
internal fun Fragment.createHistoryMarkwon(): Markwon {
    val textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16f, resources.displayMetrics)
    return Markwon.builder(requireContext())
        .usePlugin(TablePlugin.create(requireContext()))
        .usePlugin(JLatexMathPlugin.create(textSize))
        .build()
}
