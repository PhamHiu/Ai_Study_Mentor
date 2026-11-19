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

    /** Mở Gmail, chờ email mới nhất có tiêu đề/đoạn trích khớp [subjectHint] (regex, không phân biệt hoa thường) rồi mở nó. */
    fun openLatest(subjectHint: String, timeoutMs: Long = 120_000) {
        // Mở qua shell: Android 11+ không cho app test "thấy" package Gmail (package visibility)
        device.executeShellCommand("monkey -p $GMAIL -c android.intent.category.LAUNCHER 1")
        device.wait(Until.hasObject(By.pkg(GMAIL).depth(0)), 15_000)

        val pattern = Pattern.compile("(?i).*($subjectHint).*")
        val end = System.currentTimeMillis() + timeoutMs
        var mail: UiObject2? = null
        while (mail == null && System.currentTimeMillis() < end) {
            mail = device.findObject(By.text(pattern).pkg(GMAIL))
            if (mail == null) {                                        // kéo xuống để làm mới hộp thư
                device.swipe(device.displayWidth / 2, device.displayHeight / 4, device.displayWidth / 2, device.displayHeight * 3 / 4, 20)
                Thread.sleep(4_000)
            }
        }
        checkNotNull(mail) { "Không thấy email khớp '$subjectHint' trong Gmail" }.click()
        device.waitForIdle()
        Thread.sleep(2_000)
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
