package com.aistudymentor.ui.chat

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import coil3.load
import coil3.request.crossfade
import com.aistudymentor.usecase.chat.genui.GenUiBlock
import com.aistudymentor.usecase.chat.genui.GenUiResponse
import com.aistudymentor.usecase.chat.genui.GenUiSuggestedQuestion
import com.aistudymentor.usecase.chat.genui.NoticeStyle
import com.aistudymentor.utils.Pal
import com.aistudymentor.utils.mathplot.FunctionPlotter
import io.noties.markwon.Markwon
import io.noties.markwon.ext.latex.JLatexMathPlugin
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.inlineparser.MarkwonInlineParserPlugin
import org.json.JSONObject

/**
 * Dựng câu trả lời Generative UI thành view gốc an toàn (Phase 1).
 * Dùng Markwon RIÊNG (có LaTeX + bảng) để KHÔNG đụng vào Markwon mặc định của chat.
 * Chỉ vẽ các block đã whitelist — không bao giờ chạy code/HTML/JS từ nội dung AI.
 */
class GenUiRenderer(context: Context) {

    private val density = context.resources.displayMetrics.density
    private val bodyTextPx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP, 16f, context.resources.displayMetrics
    )

    private val markwon: Markwon = Markwon.builder(context)
        .usePlugin(TablePlugin.create(context))
        // Bật LaTeX nội dòng ($…$) cần MarkwonInlineParserPlugin, nếu thiếu sẽ ném IllegalState lúc dựng.
        .usePlugin(MarkwonInlineParserPlugin.create())
        .usePlugin(JLatexMathPlugin.create(bodyTextPx) { it.inlinesEnabled(true) })
        .build()

    /** Vẽ toàn bộ [response] vào [container] (LinearLayout dọc). Xóa nội dung cũ trước khi vẽ. */
    fun render(container: LinearLayout, response: GenUiResponse, onSuggested: (String) -> Unit) {
        destroyWebViews(container)
        container.removeAllViews()
        val ctx = container.context

        response.blocks.forEachIndexed { index, block ->
            val view = buildBlock(ctx, block) ?: return@forEachIndexed
            if (index > 0) (view.layoutParams as? LinearLayout.LayoutParams)?.topMargin = dp(12)
            container.addView(view)
        }

        if (response.suggestedQuestions.isNotEmpty()) {
            container.addView(buildSuggested(ctx, response.suggestedQuestions, onSuggested))
        }
    }

    /** Hủy mọi WebView (sơ đồ Mermaid) bên trong [v] — gọi trước khi vẽ lại và khi view bị recycle, tránh rò rỉ. */
    fun destroyWebViews(v: View) {
        when (v) {
            is WebView -> { v.stopLoading(); v.destroy() }
            is ViewGroup -> for (i in 0 until v.childCount) destroyWebViews(v.getChildAt(i))
        }
    }

    private fun buildBlock(ctx: Context, block: GenUiBlock): View? = when (block) {
        is GenUiBlock.Markdown -> markdownView(ctx, block.text)
        is GenUiBlock.Equation -> markdownView(ctx, "$$\n${block.latex}\n$$")
        is GenUiBlock.Table -> tableView(ctx, block)
        is GenUiBlock.Notice -> noticeView(ctx, block)
        is GenUiBlock.Diagram -> diagramView(ctx, block.code)
        is GenUiBlock.Graph -> graphView(ctx, block.spec)
        is GenUiBlock.Image -> imageView(ctx, block)
        is GenUiBlock.Unsupported -> null // đã bị validator loại; phòng xa vẫn bỏ qua
    }

    private fun markdownView(ctx: Context, md: String): TextView = baseText(ctx).apply {
        markwon.setMarkdown(this, md)
    }

    private fun tableView(ctx: Context, t: GenUiBlock.Table): View {
        val box = verticalBox(ctx)
        box.addView(baseText(ctx).apply { markwon.setMarkdown(this, tableToMarkdown(t)) })
        t.caption?.let { cap ->
            box.addView(baseText(ctx).apply {
                text = cap
                setTextColor(Pal.INK_2)
                setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Small)
                (layoutParams as LinearLayout.LayoutParams).topMargin = dp(4)
            })
        }
        return box
    }

    private fun tableToMarkdown(t: GenUiBlock.Table): String {
        fun esc(s: String) = s.replace("|", "\\|").replace("\n", " ").trim().ifEmpty { " " }
        val sb = StringBuilder()
        sb.append("| ").append(t.headers.joinToString(" | ") { esc(it) }).append(" |\n")
        sb.append("| ").append(t.headers.joinToString(" | ") { "---" }).append(" |\n")
        for (row in t.rows) sb.append("| ").append(row.joinToString(" | ") { esc(it) }).append(" |\n")
        return sb.toString()
    }

    private fun noticeView(ctx: Context, n: GenUiBlock.Notice): View {
        val (emoji, accent) = styleOf(n.style)
        val box = verticalBox(ctx).apply {
            background = GradientDrawable().apply {
                cornerRadius = 12 * density
                setColor(withAlpha(accent, 0x1A))
                setStroke(dp(1), withAlpha(accent, 0x55))
            }
        }
        box.addView(baseText(ctx).apply {
            text = emoji
            setTextColor(accent)
            setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Small_Bold)
        })
        box.addView(baseText(ctx).apply {
            markwon.setMarkdown(this, n.text)
            (layoutParams as LinearLayout.LayoutParams).topMargin = dp(4)
        })
        return box
    }

    private fun buildSuggested(ctx: Context, items: List<GenUiSuggestedQuestion>, onSuggested: (String) -> Unit): View {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = matchWidth().apply { topMargin = dp(14) }
        }
        col.addView(baseText(ctx).apply {
            text = "Câu hỏi gợi ý"
            setTextColor(Pal.INK_2)
            setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Caption_Bold)
        })
        items.forEach { q ->
            col.addView(TextView(ctx).apply {
                text = q.label
                setTextColor(Pal.TEAL_STRONG)
                setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Small_Bold)
                val padH = dp(14); val padV = dp(9)
                setPadding(padH, padV, padH, padV)
                background = GradientDrawable().apply {
                    cornerRadius = 20 * density
                    setColor(Color.TRANSPARENT)
                    setStroke(dp(1), Pal.TEAL_STRONG)
                }
                isClickable = true
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
                setOnClickListener { onSuggested(q.prompt) }
            })
        }
        return col
    }

    /**
     * SƠ ĐỒ Mermaid trong WebView ĐÃ KHÓA: không mạng, không truy cập tệp, KHÔNG cầu nối JS.
     * Chỉ nạp trang asset cục bộ; mã Mermaid truyền vào như THAM SỐ chuỗi (JSONObject.quote), không nối HTML.
     */
    @Suppress("SetJavaScriptEnabled", "DEPRECATION")
    fun diagramView(ctx: Context, code: String): View {
        val wv = WebView(ctx)
        wv.setBackgroundColor(Color.TRANSPARENT)
        wv.isHorizontalScrollBarEnabled = false
        wv.isVerticalScrollBarEnabled = false
        wv.settings.apply {
            javaScriptEnabled = true          // Mermaid cần JS; đã bù bằng khóa mạng/tệp/cầu nối bên dưới.
            allowFileAccess = false           // (bị bỏ qua cho file:///android_asset — vẫn nạp được trang cục bộ)
            allowContentAccess = false
            allowFileAccessFromFileURLs = false
            allowUniversalAccessFromFileURLs = false
            blockNetworkLoads = true          // chặn mọi tài nguyên mạng
            domStorageEnabled = false
            cacheMode = WebSettings.LOAD_NO_CACHE
        }
        wv.setNetworkAvailable(false)
        wv.layoutParams = matchWidth().apply { height = dp(220) }
        wv.webViewClient = object : WebViewClient() {
            // Chặn MỌI điều hướng ra ngoài trang asset.
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true

            override fun onPageFinished(view: WebView, url: String?) {
                val js = "renderDiagram(" + JSONObject.quote(code) + ")"
                view.evaluateJavascript(js, null)
                // Đo chiều cao sau khi Mermaid vẽ xong (2 nhịp phòng khi sơ đồ to vẽ chậm).
                view.postDelayed({ measureDiagram(view) }, 350)
                view.postDelayed({ measureDiagram(view) }, 950)
            }
        }
        wv.loadUrl("file:///android_asset/mermaid/index.html")
        return wv
    }

    /** Đọc chiều cao nội dung sơ đồ rồi co WebView vừa khít; sơ đồ lỗi/rỗng (quá thấp) ⇒ ẩn. */
    private fun measureDiagram(view: WebView) {
        view.evaluateJavascript("document.body.scrollHeight") { raw ->
            val css = raw?.trim()?.trim('"')?.toFloatOrNull() ?: return@evaluateJavascript
            val px = (css * density).toInt()
            val lp = view.layoutParams ?: return@evaluateJavascript
            if (px < dp(24)) {
                view.visibility = View.GONE
            } else {
                lp.height = px.coerceAtMost(dp(2000))
                view.layoutParams = lp
            }
        }
    }

    /** ĐỒ THỊ hàm số: tính điểm trên máy (FunctionPlotter) rồi vẽ bằng MPAndroidChart. `null` ⇒ bỏ qua block. */
    fun graphView(ctx: Context, spec: String): View? {
        val g = FunctionPlotter.parse(spec) ?: return null
        if (g.series.isEmpty()) return null
        val colors = intArrayOf(
            Color.parseColor("#0F766E"), Color.parseColor("#EA580C"),
            Color.parseColor("#7C3AED"), Color.parseColor("#16A34A")
        )
        val sets = g.series.mapIndexed { i, s ->
            val entries = s.points.map { com.github.mikephil.charting.data.Entry(it.first, it.second) }
            com.github.mikephil.charting.data.LineDataSet(entries, s.label).apply {
                color = colors[i % colors.size]
                lineWidth = 2f
                setDrawCircles(false)
                setDrawValues(false)
                mode = com.github.mikephil.charting.data.LineDataSet.Mode.LINEAR
            }
        }
        return com.github.mikephil.charting.charts.LineChart(ctx).apply {
            data = com.github.mikephil.charting.data.LineData(sets)
            description.isEnabled = false
            legend.isEnabled = g.series.size > 1
            axisRight.isEnabled = false
            xAxis.position = com.github.mikephil.charting.components.XAxis.XAxisPosition.BOTTOM
            setNoDataText("")
            setTouchEnabled(true)
            setScaleEnabled(true)
            layoutParams = matchWidth().apply { height = dp(230) }
            invalidate()
        }
    }

    /** ẢNH minh họa THẬT: tải URL http(s) bằng Coil (validator đã lọc URL an toàn). */
    private fun imageView(ctx: Context, img: GenUiBlock.Image): View {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = matchWidth()
        }
        box.addView(ImageView(ctx).apply {
            adjustViewBounds = true
            maxHeight = dp(360)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = img.caption ?: "Ảnh minh họa do AI tạo"
            layoutParams = matchWidth()
            load(img.url) { crossfade(300) }
        })
        img.caption?.let { cap ->
            box.addView(baseText(ctx).apply {
                text = cap
                setTextColor(Pal.INK_2)
                setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Small)
                gravity = Gravity.CENTER_HORIZONTAL
                (layoutParams as LinearLayout.LayoutParams).topMargin = dp(4)
            })
        }
        return box
    }

    // --- tiện ích dựng view ---

    private fun baseText(ctx: Context): TextView = TextView(ctx).apply {
        setTextColor(Pal.INK)
        setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Body)
        setLineSpacing(5 * density, 1f)
        layoutParams = matchWidth()
    }

    private fun verticalBox(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        val p = dp(12)
        setPadding(p, dp(10), p, dp(10))
        layoutParams = matchWidth()
    }

    private fun matchWidth() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun dp(v: Int) = (v * density).toInt()

    private fun withAlpha(color: Int, alpha: Int) = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    private fun styleOf(style: NoticeStyle): Pair<String, Int> = when (style) {
        NoticeStyle.INFO -> "ℹ️ Lưu ý" to Color.parseColor("#2563EB")
        NoticeStyle.WARNING -> "⚠️ Cảnh báo" to Color.parseColor("#EA580C")
        NoticeStyle.SUCCESS -> "✅ Đúng rồi" to Color.parseColor("#16A34A")
        NoticeStyle.TIP -> "💡 Mẹo" to Color.parseColor("#0F766E")
    }
}
