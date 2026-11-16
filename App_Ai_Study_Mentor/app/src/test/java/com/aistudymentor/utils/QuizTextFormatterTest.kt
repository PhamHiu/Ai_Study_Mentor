package com.aistudymentor.utils

import com.aistudymentor.utils.QuizTextFormatter.CodeBlock
import com.aistudymentor.utils.QuizTextFormatter.Paragraph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Kiểm tra việc chuẩn hóa nội dung câu hỏi do AI sinh: tiêu đề đậm, toán, dấu câu, code. */
class QuizTextFormatterTest {

    private fun plain(raw: String) = QuizTextFormatter.toPlainText(raw)

    private fun paragraph(raw: String, boldLabels: Boolean = true) =
        QuizTextFormatter.format(raw, boldLabels).single() as Paragraph

    // ── Tiêu đề đậm, nội dung thường ──

    @Test
    fun `chu trong dau sao la dam, phan con lai thuong`() {
        val spans = paragraph("**Đề bài:** Tìm x.").spans
        assertEquals("Đề bài:", spans[0].text)
        assertTrue(spans[0].bold)
        assertEquals(" Tìm x.", spans[1].text)
        assertTrue(!spans[1].bold)
    }

    @Test
    fun `nhan ngan dau dong la dam`() {
        val spans = paragraph("Đáp án: Hà Nội").spans
        assertEquals("Đáp án:", spans[0].text)
        assertTrue(spans[0].bold)
        assertTrue(!spans[1].bold)
    }

    @Test
    fun `lua chon trac nghiem khong to dam nhan`() {
        assertTrue(paragraph("Đáp án: Hà Nội", boldLabels = false).spans.none { it.bold })
    }

    @Test
    fun `dong tieu de markdown la dam va bo dau thang`() {
        val spans = paragraph("### Giải thích\nVì 2 + 3 = 5.").spans
        assertEquals("Giải thích", spans[0].text)
        assertTrue(spans[0].bold)
    }

    // ── Toán ──

    @Test
    fun `lenh latex doi sang ky hieu`() {
        assertEquals("Cho a ≤ b, a ≠ 0 và α + β = 180°.", plain("Cho \$a \\le b\$, \$a \\neq 0\$ và \$\\alpha + \\beta = 180^\\circ\$."))
    }

    @Test
    fun `phan so va can`() {
        assertEquals("(a+b)/2", plain("\$\\frac{a+b}{2}\$"))
        assertEquals("(1/2+1)/3", plain("\$\\frac{\\frac{1}{2}+1}{3}\$"))
        assertEquals("√(x+1) = 3", plain("\\( \\sqrt{x+1} = 3 \\)"))
    }

    @Test
    fun `so mu va chi so tach thanh doan rieng`() {
        val spans = paragraph("\$x^2 + CO_2\$").spans
        assertEquals(listOf("x", "2", " + CO", "2"), spans.map { it.text })
        assertEquals(listOf(0, 1, 0, -1), spans.map { it.script })
    }

    // ── Dấu câu ──

    @Test
    fun `bo khoang trang truoc dau cau va them sau dau phay`() {
        assertEquals("Vì 2 + 3 = 5, nên đáp án là 5. Đúng không?", plain("Vì 2 + 3 = 5 ,nên đáp án là 5 . Đúng không ?"))
    }

    @Test
    fun `khong pha so thap phan, gio, toan tu lap trinh`() {
        val text = "số 3,14; lúc 12:30; toán tử != và **; std::cout; 10 % 3"
        assertEquals(text, plain(text))
    }

    @Test
    fun `giu nguyen cho trong can dien va ky tu xuong dong trong cau hoi lap trinh`() {
        assertEquals("Thủ đô của Việt Nam là ____.", plain("Thủ đô của Việt Nam là ____ ."))
        assertEquals("Ký tự \\n dùng để làm gì?", plain("Ký tự \\n dùng để làm gì ?"))
    }

    // ── Code ──

    @Test
    fun `code trong dong giu nguyen tung ky tu`() {
        val code = paragraph("Kết quả của `print(2 ** 3)` là gì?").spans.single { it.code }
        assertEquals("print(2 ** 3)", code.text)
    }

    @Test
    fun `khoi code co hang rao tach rieng kem ten ngon ngu`() {
        val blocks = QuizTextFormatter.format("In ra gì?\n```python\nx = 5\nprint(x)\n```")
        assertEquals(CodeBlock("python", "x = 5\nprint(x)"), blocks[1])
    }

    @Test
    fun `code khong co hang rao van duoc nhan ra`() {
        val blocks = QuizTextFormatter.format("In ra gì?\nx = 5\ny = 10\nprint(x + y)\nChọn đáp án đúng.")
        assertEquals(CodeBlock("", "x = 5\ny = 10\nprint(x + y)"), blocks[1])
        assertEquals(3, blocks.size)
    }

    @Test
    fun `dong toan dung rieng khong bi coi la code`() {
        assertTrue(QuizTextFormatter.format("Cho hàm số:\ny = 2x + 1\nTìm y khi x = 3.").none { it is CodeBlock })
    }

    // ── Tô màu code ──

    @Test
    fun `to mau tu khoa, chuoi, chu thich, so`() {
        val code = "for i in range(3):  # lặp\n    print(\"a\", 1)"
        val kinds = CodeHighlighter.highlight(code, "python").associate { code.substring(it.start, it.end) to it.kind }
        assertEquals(CodeHighlighter.Kind.KEYWORD, kinds["for"])
        assertEquals(CodeHighlighter.Kind.FUNCTION, kinds["range"])
        assertEquals(CodeHighlighter.Kind.COMMENT, kinds["# lặp"])
        assertEquals(CodeHighlighter.Kind.STRING, kinds["\"a\""])
        assertEquals(CodeHighlighter.Kind.NUMBER, kinds["1"])
    }

    @Test
    fun `dau thang trong C la chi thi, khong phai chu thich`() {
        val code = "#include <stdio.h>\nint main() { return 0; } // xong"
        val tokens = CodeHighlighter.highlight(code)
        assertEquals(CodeHighlighter.Kind.KEYWORD, tokens.first().kind)
        assertEquals("#include", code.substring(tokens.first().start, tokens.first().end))
        assertEquals(CodeHighlighter.Kind.COMMENT, tokens.last().kind)
    }
}
