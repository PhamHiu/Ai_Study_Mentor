package com.aistudymentor.testing

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue

/**
 * Test chỉ chạy được 1 lần trên tài khoản thật (tạo tài khoản B, đổi mật khẩu B, thiết lập hồ sơ lần đầu của B).
 * Mặc định BỎ QUA trong `connectedDebugAndroidTest`; chạy riêng bằng:
 * `./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.oneShot=true
 *   -Pandroid.testInstrumentationRunnerArguments.class=<tên lớp test>`
 */
fun assumeOneShotRun() = assumeTrue(
    "Test 1 lần trên tài khoản thật — chạy với -P...oneShot=true",
    InstrumentationRegistry.getArguments().getString("oneShot") == "true"
)
