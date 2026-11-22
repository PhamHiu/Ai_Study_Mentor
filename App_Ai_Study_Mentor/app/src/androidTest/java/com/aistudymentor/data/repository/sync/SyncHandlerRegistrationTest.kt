package com.aistudymentor.data.repository.sync

import com.aistudymentor.utils.AppConstants.SyncEntity
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import javax.inject.Inject

/** A2-M7 — Hilt có đúng 10 `ISyncHandler`, mỗi loại trong `SyncEntity.ORDER` đúng 1 handler (thiếu / trùng ⇒ đỏ). */
@HiltAndroidTest
class SyncHandlerRegistrationTest {
    @get:Rule val hilt = HiltAndroidRule(this)
    @Inject lateinit var handlers: Set<@JvmSuppressWildcards ISyncHandler>

    @Before fun setUp() { hilt.inject() }

    @Test fun t46_du10Handler_MoiLoai1() {
        assertEquals(SyncEntity.ORDER.size, handlers.size)
        assertEquals(SyncEntity.ORDER.sorted(), handlers.map { it.entity }.sorted())
    }
}
