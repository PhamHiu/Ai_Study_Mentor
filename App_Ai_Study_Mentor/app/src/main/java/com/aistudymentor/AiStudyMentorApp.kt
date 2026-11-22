package com.aistudymentor

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.aistudymentor.notification.NotificationHelper
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

/**
 * Application của app: khởi động Hilt và cấp HiltWorkerFactory cho WorkManager
 * (WorkManagerInitializer mặc định đã tắt trong AndroidManifest.xml).
 * Tạo notification channel cho thông báo push ([NotificationHelper]).
 */
@HiltAndroidApp
class AiStudyMentorApp : Application(), Configuration.Provider, SingletonImageLoader.Factory {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var notificationHelper: NotificationHelper

    // Coil3 cần fetcher mạng tường minh để tải ảnh URL (ảnh AI sinh ra).
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory()) }
            .build()

    override fun onCreate() {
        super.onCreate()
        // Giao diện SÁNG cố định (yêu cầu thiết kế): không theo chế độ tối của hệ thống.
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
        notificationHelper.createChannels()
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}
