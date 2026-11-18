package com.aistudymentor.ui.progress

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Rect
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.utils.AnswerReviewTimer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Đo phần nội dung câu trả lời cũ thực sự nhìn thấy trong viewport.
 * Không tính danh sách preview/bookmark, input, header, thời gian bị modal che hay chạy nền.
 * Mỗi màn chỉ chọn một UID đang nhìn thấy; repository hợp khoảng để nhiều cửa sổ không cộng đôi.
 */
class AnswerReviewObserver(
    fragment: Fragment,
    private val viewModel: AnswerReviewViewModel,
    private val root: View,
    private val viewport: View,
    private val recycler: RecyclerView,
    private val adapter: ListAdapter<MessageEntity, *>,
    private val bodyIds: IntArray
) : DefaultLifecycleObserver {
    private val owner = fragment.viewLifecycleOwner
    private val power = root.context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val keyguard = root.context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
    private val timer = AnswerReviewTimer()
    private var resumed = false
    private var job: Job? = null
    private val focus = ViewTreeObserver.OnWindowFocusChangeListener { sample() }
    private val scroll = ViewTreeObserver.OnScrollChangedListener { sample() }

    init {
        root.viewTreeObserver.addOnWindowFocusChangeListener(focus)
        root.viewTreeObserver.addOnScrollChangedListener(scroll)
        owner.lifecycle.addObserver(this)
    }

    override fun onResume(owner: LifecycleOwner) {
        resumed = true
        sample()
        job = owner.lifecycleScope.launch {
            while (isActive) {
                delay(1_000)
                sample()
            }
        }
    }

    override fun onPause(owner: LifecycleOwner) {
        resumed = false
        job?.cancel()
        job = null
        sample()
    }

    private fun sample() {
        val uid = if (resumed && root.hasWindowFocus() && power.isInteractive && !keyguard.isKeyguardLocked)
            visibleAnswer() else null
        viewModel.record(timer.sample(uid, SystemClock.elapsedRealtime(), System.currentTimeMillis()))
    }

    private fun visibleAnswer(): String? {
        if (!viewport.isShown) return null
        val area = Rect()
        if (!viewport.getGlobalVisibleRect(area)) return null
        for (i in 0 until recycler.childCount) {
            val child = recycler.getChildAt(i)
            val position = recycler.getChildAdapterPosition(child)
            val message = adapter.currentList.getOrNull(position) ?: continue
            if (!viewModel.accepts(message.uid) || message.sender != "ai") continue
            for (id in bodyIds) {
                val content = child.findViewById<View>(id) ?: continue
                if (!content.isShown || (content is TextView && content.text.isBlank())) continue
                val visible = Rect()
                if (!content.getGlobalVisibleRect(visible) || !visible.intersect(area)) continue
                val minimum = minOf(content.height, (48 * root.resources.displayMetrics.density).toInt())
                if (minimum > 0 && visible.height() >= minimum && visible.width() > 0) return message.uid
            }
        }
        return null
    }

    override fun onDestroy(owner: LifecycleOwner) {
        resumed = false
        job?.cancel()
        sample()
        val tree = root.viewTreeObserver
        if (tree.isAlive) {
            tree.removeOnWindowFocusChangeListener(focus)
            tree.removeOnScrollChangedListener(scroll)
        }
        owner.lifecycle.removeObserver(this)
    }
}
