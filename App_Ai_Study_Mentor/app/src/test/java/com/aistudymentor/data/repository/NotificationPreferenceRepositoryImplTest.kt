package com.aistudymentor.data.repository

import com.aistudymentor.utils.SecureStorage
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPreferenceRepositoryImplTest {

    /** SecureStorage giả lưu trong bộ nhớ; dùng chung giữa 2 repository để giả lập mở lại app. */
    private val saved = mutableMapOf<String, String>()
    private val storage = mockk<SecureStorage> {
        val key = slot<String>()
        val value = slot<String>()
        every { putStringCommitted(capture(key), capture(value)) } answers {
            saved[key.captured] = value.captured
            true
        }
        every { getString(capture(key)) } answers { saved[key.captured] }
    }

    @Test fun newAccountDefaultsToOn() = runTest {
        val prefs = NotificationPreferenceRepositoryImpl(storage).observe("A").first()
        assertEquals(NotificationPreferences(globalEnabled = true), prefs)
    }

    @Test fun choicesPersistAcrossRestartAndStaySeparatePerAccount() = runTest {
        val repo = NotificationPreferenceRepositoryImpl(storage)
        repo.setGlobalEnabled("A", false)

        val reopened = NotificationPreferenceRepositoryImpl(storage)
        assertEquals(NotificationPreferences(false), reopened.observe("A").first())
        assertEquals(NotificationPreferences(true), reopened.observe("B").first())
    }

    @Test fun failedWritePreservesLastSavedChoice() = runTest {
        val repo = NotificationPreferenceRepositoryImpl(storage)
        every { storage.putStringCommitted(any(), any()) } returns false
        assertTrue(runCatching { repo.setGlobalEnabled("A", false) }.isFailure)
        assertTrue(repo.observe("A").first().globalEnabled)
        assertTrue(NotificationPreferenceRepositoryImpl(storage).observe("A").first().globalEnabled)
    }

    @Test fun turningOffThenOnAgainIsRemembered() = runTest {
        val repo = NotificationPreferenceRepositoryImpl(storage)
        repo.setGlobalEnabled("A", false)
        assertFalse(repo.observe("A").first().globalEnabled)
        repo.setGlobalEnabled("A", true)
        assertTrue(NotificationPreferenceRepositoryImpl(storage).observe("A").first().globalEnabled)
    }

    @Test fun reminderIsEffectiveOnlyWhenSwitchAndOsPermissionAllow() {
        for (global in listOf(true, false)) for (os in listOf(true, false)) {
            assertEquals(global && os, NotificationPreferences(global).isReminderEffective(os))
        }
    }
}
