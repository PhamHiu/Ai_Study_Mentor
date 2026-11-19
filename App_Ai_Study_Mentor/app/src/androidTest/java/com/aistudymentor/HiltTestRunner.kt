package com.aistudymentor

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner
import androidx.work.Configuration
import androidx.work.WorkManager
import dagger.hilt.android.testing.HiltTestApplication

/**
 * Runner chung cho mọi test trên thiết bị: chạy app bằng [HiltTestApplication].
 * - Test có `@HiltAndroidTest` tự dựng đồ thị Hilt qua `HiltAndroidRule` (Fragment/Activity thật).
 * - Test không dùng Hilt (Room trong bộ nhớ của D) không bị ảnh hưởng: Hilt chỉ dựng khi có rule.
 * WorkManager mặc định đã tắt trong AndroidManifest ⇒ khởi tạo cấu hình mặc định để màn nào gọi tới cũng không lỗi.
 */
class HiltTestRunner : AndroidJUnitRunner() {

    override fun newApplication(cl: ClassLoader, className: String, context: Context): Application =
        super.newApplication(cl, HiltTestApplication::class.java.name, context)

    override fun callApplicationOnCreate(app: Application) {
        super.callApplicationOnCreate(app)
        WorkManager.initialize(app, Configuration.Builder().build())
    }
}
