package com.aistudymentor

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/**
 * Application của app: khởi động Hilt và cấp HiltWorkerFactory cho WorkManager
 * (WorkManagerInitializer mặc định đã tắt trong AndroidManifest.xml).
 * Tạo notification channel: thêm khi làm NotificationHelper (giai đoạn Thông báo).
 */
@HiltAndroidApp
class AiStudyMentorApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}
