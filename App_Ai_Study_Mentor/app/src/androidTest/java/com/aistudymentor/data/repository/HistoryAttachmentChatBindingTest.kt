package com.aistudymentor.data.repository

import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.view.ContextThemeWrapper
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.R
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.ui.chat.MessageAdapter
import com.aistudymentor.utils.RewardTheme
import com.aistudymentor.ui.theme.styleRes
import io.noties.markwon.Markwon
import java.io.File
import java.util.concurrent.FutureTask
import org.junit.Assert.*
import org.junit.Test

/** Hồi quy runtime: error(resource) của Coil 3 phải resolve extension, không phải kotlin.error(). */
class HistoryAttachmentChatBindingTest {
    private fun onMain(block: () -> Unit) {
        val task = FutureTask<Unit> { block(); Unit }
        InstrumentationRegistry.getInstrumentation().runOnMainSync(task)
        task.get()
    }
    @Test fun imageRowBuildsRequestAndOpensByUidWithoutThrowing() = onMain {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val context = ContextThemeWrapper(app, RewardTheme.DEFAULT.styleRes)
        val path = File(app.filesDir,"attachments/missing-binding-test.jpg").path
        val row = MessageEntity(conversationLocalId = 1, sender = "user", content = "Đề ảnh",
            localAttachmentUri = path, createdAt = 1)
        var opened: String? = null
        val adapter = MessageAdapter(Markwon.create(context), {}, { _, _ -> }, {}, {},
            onAttachmentClick = { opened = it.uid })
        adapter.submitList(listOf(row))
        val holder = adapter.onCreateViewHolder(FrameLayout(context), adapter.getItemViewType(0))
        adapter.onBindViewHolder(holder,0)
        val card = holder.itemView.findViewById<View>(R.id.cardUserImage)
        assertEquals(View.VISIBLE, card.visibility)
        assertTrue(card.performClick())
        assertEquals(row.uid, opened)
        adapter.onViewRecycled(holder)
    }

    @Test fun pdfThenTextRowClearsAttachmentAndPdfClickKeepsMessageIdentity() = onMain {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val context = ContextThemeWrapper(app, RewardTheme.DEFAULT.styleRes)
        val pdf = MessageEntity(conversationLocalId = 1, sender = "user", content = "Đề PDF",
            localAttachmentUri = File(app.filesDir,"attachments/test.pdf").path, createdAt = 1)
        val text = pdf.copy(uid = "text-only", localAttachmentUri = null, content = "Chỉ có chữ")
        var opened: String? = null
        val adapter = MessageAdapter(Markwon.create(context), {}, { _, _ -> }, {}, {},
            onAttachmentClick = { opened = it.uid })
        adapter.submitList(listOf(pdf,text))
        val holder = adapter.onCreateViewHolder(FrameLayout(context), adapter.getItemViewType(0))
        adapter.onBindViewHolder(holder,0)
        val badge = holder.itemView.findViewById<View>(R.id.layoutPdfBadge)
        assertEquals(View.VISIBLE, badge.visibility)
        assertTrue(badge.performClick())
        assertEquals(pdf.uid, opened)
        adapter.onBindViewHolder(holder,1)
        assertEquals(View.GONE, badge.visibility)
        assertEquals(View.GONE, holder.itemView.findViewById<View>(R.id.cardUserImage).visibility)
        adapter.onViewRecycled(holder)
    }
}
