package com.aistudymentor.ui.chat

import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.recyclerview.widget.RecyclerView
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.R
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.ui.theme.styleRes
import com.aistudymentor.utils.RewardTheme
import io.noties.markwon.Markwon
import java.util.UUID
import java.util.concurrent.FutureTask
import org.junit.Assert.*
import org.junit.Test

class ChatXpBadgeBindingTest {
    private fun onMain(block: () -> Unit) {
        val task = FutureTask<Unit> { block(); Unit }
        InstrumentationRegistry.getInstrumentation().runOnMainSync(task)
        task.get()
    }

    @Test fun sampleAnswerWithoutLedgerDoesNotShowDefaultFiveXp() = onMain {
        val (adapter, parent) = adapter()
        adapter.submitList(listOf(message()))
        val holder = adapter.onCreateViewHolder(parent, adapter.getItemViewType(0))
        adapter.onBindViewHolder(holder, 0)
        assertEquals(View.GONE, holder.itemView.findViewById<View>(R.id.layoutAiXpBadge).visibility)
        assertEquals("", holder.itemView.findViewById<TextView>(R.id.tvAiXpBadge).text.toString())
        adapter.onViewRecycled(holder)
    }

    @Test fun actualAmountAndMessageUidAreUsedWhenViewIsRecycled() = onMain {
        val (adapter, parent) = adapter()
        val rewarded = message()
        val sample = message()
        adapter.submitList(listOf(rewarded, sample))
        adapter.submitXp(mapOf(rewarded.uid.uppercase() to 7L, sample.uid to 0L))
        val holder = adapter.onCreateViewHolder(parent, adapter.getItemViewType(0))
        adapter.onBindViewHolder(holder, 0)
        val badge = holder.itemView.findViewById<TextView>(R.id.tvAiXpBadge)
        val container = holder.itemView.findViewById<View>(R.id.layoutAiXpBadge)
        assertEquals(View.VISIBLE, container.visibility)
        assertEquals("+7 XP", badge.text.toString())
        assertTrue(badge.contentDescription.toString().contains("7"))
        adapter.onBindViewHolder(holder, 1)
        assertEquals(View.GONE, container.visibility)
        assertEquals("", badge.text.toString())
        adapter.onViewRecycled(holder)
    }

    @Test fun ledgerUpdatesOnlyBadgeAndClearsItOnReadFailure() = onMain {
        val (adapter, parent) = adapter()
        val row = message()
        adapter.submitList(listOf(row))
        val holder = adapter.onCreateViewHolder(parent, adapter.getItemViewType(0))
        adapter.onBindViewHolder(holder, 0)
        // Đại diện nội dung/hiệu ứng đang đọc; cập nhật XP không được bind lại toàn câu trả lời.
        val intro = holder.itemView.findViewById<TextView>(R.id.tvAiIntro)
        intro.text = "Đang đọc lời giải"
        var update: Any? = null
        adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onItemRangeChanged(positionStart: Int, itemCount: Int, payload: Any?) {
                assertEquals(0, positionStart)
                assertEquals(1, itemCount)
                update = payload
            }
        })
        adapter.submitXp(mapOf(row.uid to 5L))
        adapter.onBindViewHolder(holder, 0, mutableListOf(checkNotNull(update)))
        assertEquals("+5 XP", holder.itemView.findViewById<TextView>(R.id.tvAiXpBadge).text.toString())
        assertEquals("Đang đọc lời giải", intro.text.toString())
        adapter.submitXp(emptyMap())
        adapter.onBindViewHolder(holder, 0, mutableListOf(checkNotNull(update)))
        assertEquals(View.GONE, holder.itemView.findViewById<View>(R.id.layoutAiXpBadge).visibility)
        assertEquals("Đang đọc lời giải", intro.text.toString())
        adapter.onViewRecycled(holder)
    }

    private fun message() = MessageEntity(uid = UUID.randomUUID().toString(),
        conversationLocalId = 1, sender = "ai", content = "Lời giải đã lưu", createdAt = 1)

    private fun adapter(): Pair<MessageAdapter, FrameLayout> {
        val context = ContextThemeWrapper(
            InstrumentationRegistry.getInstrumentation().targetContext, RewardTheme.DEFAULT.styleRes)
        return MessageAdapter(Markwon.create(context), {}, { _, _ -> }, {}, {}) to FrameLayout(context)
    }
}
