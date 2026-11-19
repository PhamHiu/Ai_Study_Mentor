package com.aistudymentor.testing

import android.os.SystemClock

/**
 * Chờ tới khi [check] không ném lỗi (vd 1 lệnh Espresso `onView(...).check(...)`), tối đa [timeoutMs].
 * Dùng cho bước có thời gian thật: splash 4 giây, gọi Supabase thật, chờ email OTP.
 */
fun waitUntil(timeoutMs: Long = 10_000, intervalMs: Long = 200, check: () -> Unit) {
    val end = SystemClock.uptimeMillis() + timeoutMs
    while (true) {
        try {
            check(); return
        } catch (e: Throwable) {
            if (SystemClock.uptimeMillis() > end) throw e
            SystemClock.sleep(intervalMs)
        }
    }
}
