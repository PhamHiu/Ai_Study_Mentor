package com.aistudymentor.usecase.profile

import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.repository.IAccountRepository
import com.aistudymentor.data.repository.INotificationPreferenceRepository
import com.aistudymentor.data.repository.NotificationPreferences
import com.aistudymentor.utils.AppResult
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPreferenceUseCasesTest {

    private val profile = MutableStateFlow<ProfileEntity?>(null)
    private val account = mockk<IAccountRepository> { every { observeProfile() } returns profile }

    /** Lựa chọn khác nhau cho 2 tài khoản để thấy đổi tài khoản thì đổi theo. */
    private val prefs = mockk<INotificationPreferenceRepository>(relaxUnitFun = true) {
        every { observe("A") } returns flowOf(NotificationPreferences(globalEnabled = false))
        every { observe("B") } returns flowOf(NotificationPreferences(reminderEnabled = false))
    }

    private fun user(uid: String) = ProfileEntity(userUid = uid, email = "$uid@x.vn", updatedAt = 0)

    @Test fun observeFollowsTheSignedInAccount() = runTest {
        val observe = ObserveNotificationPreferencesUseCase(account, prefs)
        assertNull(observe().first())
        profile.value = user("A")
        assertEquals(NotificationPreferences(globalEnabled = false), observe().first())
        profile.value = user("B")
        assertEquals(NotificationPreferences(reminderEnabled = false), observe().first())
    }

    @Test fun setWithoutProfileFailsAndWritesNothing() = runTest {
        val set = SetNotificationPreferenceUseCase(account, prefs)
        assertTrue(set(SetNotificationPreferenceUseCase.Switch.GLOBAL, false) is AppResult.Error)
        coVerify(exactly = 0) { prefs.setGlobalEnabled(any(), any()) }
    }

    @Test fun setWritesForCurrentAccountOnly() = runTest {
        profile.value = user("B")
        val set = SetNotificationPreferenceUseCase(account, prefs)
        assertTrue(set(SetNotificationPreferenceUseCase.Switch.REMINDER, false) is AppResult.Success)
        coVerify(exactly = 1) { prefs.setReminderEnabled("B", false) }
        coVerify(exactly = 0) { prefs.setReminderEnabled("A", any()) }
    }
}
