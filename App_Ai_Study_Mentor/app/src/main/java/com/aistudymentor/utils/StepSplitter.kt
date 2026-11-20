package com.aistudymentor.utils

/**
 * Tách lời giải theo bước thành: phần mở đầu · các bước · phần kết.
 *
 * - Bước = dòng BẮT ĐẦU bằng "Bước N:" (hoặc "Bước N.") với N tăng liên tục từ 1.
 *   Dòng "Bước N" sai thứ tự (vd nhắc lại "Bước 1: …" bên trong Bước 2) được coi là nội dung, không mở bước mới.
 * - Nội dung bước là MỌI dòng sau tiêu đề tới bước kế tiếp hoặc tới dòng kết ("Kết luận:", "Đáp số:", "Đáp án:"),
 *   giữ nguyên xuống dòng để công thức Toán nằm mỗi phép một dòng.
 *
 * Hàm thuần ⇒ kiểm thử trên JVM.
 */
object StepSplitter {

    data class Step(val number: Int, val title: String, val body: String) {
        /** Tiêu đề kết thúc bằng ":" (để được tô đậm như tiêu đề đoạn) + nội dung ở các dòng dưới. */
        fun displayText(): String {
            val head = title.trim().trimEnd(':', '.', ' ').takeIf { it.isNotEmpty() }?.let { "$it:" }
            return listOfNotNull(head, body.takeIf { it.isNotBlank() }).joinToString("\n")
        }
    }

    data class Result(val intro: String, val steps: List<Step>, val outro: String)

    private val STEP_HEAD = Regex("^\\s*(?:\\*\\*)?Bước\\s*(\\d+)\\s*(?:\\*\\*)?\\s*[:.]\\s*(?:\\*\\*)?\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val OUTRO_HEAD = Regex("^\\s*(?:\\*\\*)?(?:Kết luận|Đáp số|Đáp án)\\s*(?:\\*\\*)?\\s*:", RegexOption.IGNORE_CASE)
    private val SECOND_STEP_HEAD = Regex("(?im)^\\s*(?:\\*\\*)?Bước\\s*2\\s*(?:\\*\\*)?\\s*[:.]")

    fun split(text: String): Result {
        val introLines = mutableListOf<String>()
        val outroLines = mutableListOf<String>()
        val steps = mutableListOf<Step>()
        var currentTitle: String? = null
        val currentBody = mutableListOf<String>()
        var inOutro = false

        fun closeStep() {
            val title = currentTitle ?: return
            steps += Step(steps.size + 1, title.replace("**", "").trim(), tidy(currentBody))
            currentTitle = null
            currentBody.clear()
        }

        for (raw in text.lines()) {
            val line = raw.trimEnd()
            if (inOutro) {
                outroLines += line
                continue
            }
            val head = STEP_HEAD.matchEntire(line)
            val expected = steps.size + if (currentTitle != null) 2 else 1
            if (head != null && head.groupValues[1].toIntOrNull() == expected) {
                closeStep()
                currentTitle = head.groupValues[2]
                continue
            }
            if (currentTitle != null && OUTRO_HEAD.containsMatchIn(line)) {
                closeStep()
                inOutro = true
                outroLines += line
                continue
            }
            if (currentTitle != null) currentBody += line else introLines += line
        }
        closeStep()
        return Result(tidy(introLines), steps, tidy(outroLines))
    }

    /**
     * Siết dòng trống thừa AI hay chèn trong lời giải: bỏ dòng trống ngay SAU dòng giải thích kết thúc bằng ":"
     * và ngay TRƯỚC dòng biến đổi mở đầu bằng "⇔" / "⇒" — giải thích dính liền công thức của nó, chỉ giữ khoảng trống giữa các ý.
     */
    fun tightenMathSpacing(text: String): String {
        val lines = text.lines()
        val out = mutableListOf<String>()
        for ((i, line) in lines.withIndex()) {
            if (line.isNotBlank()) {
                out += line
                continue
            }
            val prev = out.lastOrNull()?.trimEnd()
            val next = lines.drop(i + 1).firstOrNull { it.isNotBlank() }?.trimStart()
            val afterLabel = prev != null && prev.endsWith(":")
            val beforeChain = next != null && (next.startsWith("⇔") || next.startsWith("⇒"))
            if (!afterLabel && !beforeChain && out.lastOrNull()?.isNotBlank() == true) out += ""
        }
        return out.joinToString("\n").trim()
    }

    /** Chữ đang chảy về ở phong cách Từng bước: chỉ giữ tới hết Bước 1 (khớp với bản lộ dần), không nhá các bước sau. */
    fun cutBeforeSecondStep(text: String): String =
        SECOND_STEP_HEAD.find(text)?.let { text.substring(0, it.range.first).trimEnd() } ?: text

    private fun tidy(lines: List<String>): String =
        lines.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()
}
