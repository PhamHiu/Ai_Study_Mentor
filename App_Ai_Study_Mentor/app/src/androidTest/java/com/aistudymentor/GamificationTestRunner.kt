package com.aistudymentor

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner

/** Không khởi tạo Hilt / dữ liệu demo / WorkManager. Test tự tạo Room trong bộ nhớ. */
class GamificationTestRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader, className: String, context: Context): Application =
        super.newApplication(cl, Application::class.java.name, context)
}
