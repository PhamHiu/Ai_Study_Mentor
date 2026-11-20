package com.aistudymentor.data.repository

import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.file.ProgressJsonStore
import java.io.File
import java.util.UUID
import java.util.WeakHashMap

/** Mỗi DB test có thư mục riêng; không mở file JSON hoặc DB thật của tài khoản demo. */
private val testFiles = WeakHashMap<AppDatabase, ProgressJsonStore>()
internal fun progressFiles(db: AppDatabase): ProgressJsonStore = synchronized(testFiles) {
    testFiles.getOrPut(db) {
        ProgressJsonStore(File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "progress-json-tests/" + UUID.randomUUID()))
    }
}
