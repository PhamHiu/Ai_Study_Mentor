package com.aistudymentor.testing

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.util.regex.Pattern

/**
 * Đọc email trong app Gmail trên emulator bằng UiAutomator (tài khoản B đã thêm sẵn vào máy).
 * Dùng cho E2E thật: lấy mã OTP 6 số, bấm liên kết xác nhận đăng ký. Chỉ đọc email mới nhất khớp [subjectHint].
 */
object GmailReader {

    private const val GMAIL = "com.google.android.gm"
    private val device: UiDevice get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    /**
     * Mở Gmail, tìm bằng ô tìm kiếm với [query] trong MỌI thư mục (`in:anywhere` — email Supabase hay rơi vào Spam),
     * chờ tới khi có kết quả có tiêu đề khớp [subjectHint] (regex) rồi mở email mới nhất (kết quả đầu tiên).
     */
    fun openLatest(subjectHint: String, query: String = "from:supabase", timeoutMs: Long = 120_000) {
        // Mở qua shell: Android 11+ không cho app test "thấy" package Gmail (package visibility)
        device.executeShellCommand("monkey -p $GMAIL -c android.intent.category.LAUNCHER 1")
        device.wait(Until.hasObject(By.pkg(GMAIL).depth(0)), 15_000)

        val pattern = Pattern.compile("(?i).*($subjectHint).*")
        val end = System.currentTimeMillis() + timeoutMs
        var mail: UiObject2? = null
        while (mail == null && System.currentTimeMillis() < end) {
            search("in:anywhere $query")
            mail = device.wait(Until.findObject(By.text(pattern).pkg(GMAIL)), 8_000)
            if (mail == null) Thread.sleep(5_000)                      // email chưa tới ⇒ chờ rồi tìm lại
        }
        checkNotNull(mail) { "Không thấy email khớp '$subjectHint' (đã tìm cả Spam)" }.click()
        device.waitForIdle()
        Thread.sleep(2_000)
    }

    /** Gõ [q] vào ô tìm kiếm của Gmail rồi Enter. */
    private fun search(q: String) {
        val bar = device.wait(Until.findObject(By.text(Pattern.compile("(?i)Search in mail|Tìm trong thư.*")).pkg(GMAIL)), 5_000)
            ?: device.findObject(By.res(GMAIL, "open_search"))
        bar?.click()
        val input = device.wait(Until.findObject(By.clazz("android.widget.EditText").pkg(GMAIL)), 5_000)
            ?: error("Không mở được ô tìm kiếm Gmail")
        input.text = q
        device.pressEnter()
        device.waitForIdle()
    }

    /** Trong email đang mở: tìm dãy 6 chữ số đầu tiên (mã OTP). */
    fun readSixDigitCode(timeoutMs: Long = 15_000): String {
        val six = Pattern.compile("(?s).*?\\b(\\d{6})\\b.*")
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            device.findObjects(By.text(six).pkg(GMAIL)).forEach { o ->
                Regex("\\b(\\d{6})\\b").find(o.text.orEmpty())?.let { return it.groupValues[1] }
            }
            Thread.sleep(1_000)
        }
        error("Không đọc được mã 6 số trong email")
    }

    /** Trong email đang mở: bấm liên kết có chữ khớp [linkHint] (regex). */
    fun clickLink(linkHint: String, timeoutMs: Long = 15_000) {
        val link = device.wait(Until.findObject(By.text(Pattern.compile("(?i).*($linkHint).*")).pkg(GMAIL)), timeoutMs)
        checkNotNull(link) { "Không thấy liên kết '$linkHint' trong email" }.click()
        // Hệ thống có thể hỏi mở bằng app nào ⇒ chọn AI Study Mentor nếu có
        device.wait(Until.findObject(By.text(Pattern.compile("(?i)AI Study Mentor|App_Ai_Study_Mentor"))), 5_000)?.click()
        device.wait(Until.findObject(By.text(Pattern.compile("(?i)Always|Luôn luôn|Just once|Chỉ một lần"))), 3_000)?.click()
    }
}
