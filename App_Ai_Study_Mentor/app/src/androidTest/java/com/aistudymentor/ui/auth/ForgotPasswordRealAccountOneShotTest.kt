package com.aistudymentor.ui.auth

import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import com.aistudymentor.MainActivity
import com.aistudymentor.R
import com.aistudymentor.data.repository.AuthRepositoryImpl
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.di.AuthModule
import com.aistudymentor.testing.GmailReader
import com.aistudymentor.testing.RealAccounts
import com.aistudymentor.testing.UiFlows
import com.aistudymentor.testing.UiFlows.destination
import com.aistudymentor.testing.assumeOneShotRun
import com.aistudymentor.testing.waitUntil
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dagger.hilt.components.SingletonComponent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import javax.inject.Singleton

/**
 * Module 04/05 — E2E bằng Supabase THẬT, tài khoản B: Quên mật khẩu ⇒ gửi mã ⇒ đọc mã OTP 6 số trong Gmail
 * (tìm cả Spam) ⇒ nhập mã ⇒ app mở màn Đặt mật khẩu mới. KHÔNG đổi mật khẩu (việc đó ở Module 05.1).
 * Mỗi lần chạy gửi 1 email thật (Supabase giới hạn số email/giờ) ⇒ chỉ chạy khi gọi riêng với oneShot=true.
 */
@HiltAndroidTest
@UninstallModules(AuthModule::class)
class ForgotPasswordRealAccountOneShotTest {

    @Module
    @InstallIn(SingletonComponent::class)
    object RealAuthModule {
        @Provides @Singleton
        fun auth(real: AuthRepositoryImpl): IAuthRepository = real
    }

    @get:Rule val hilt = HiltAndroidRule(this)

    @Test fun accountB_forgot_otpFromGmail_opensUpdatePassword() {
        assumeOneShotRun()
        forgotUntilUpdatePassword().close()
    }

    /**
     * Module 05.1 — chạy 1 lần: đổi mật khẩu B thành [RealAccounts.B_NEW_PASSWORD] qua giao diện,
     * rồi kiểm mật khẩu mới đăng nhập được (gọi Supabase thật).
     */
    @Test fun accountB_changePasswordTo123a123() {
        assumeOneShotRun()
        val s = forgotUntilUpdatePassword()
        onView(withId(R.id.edtPassword)).perform(replaceText(RealAccounts.B_NEW_PASSWORD))
        onView(withId(R.id.edtConfirm)).perform(replaceText(RealAccounts.B_NEW_PASSWORD))
        closeSoftKeyboard()
        onView(withId(R.id.btnSave)).perform(scrollTo(), click())
        waitUntil(30_000) { org.junit.Assert.assertTrue(destination(s) != R.id.updatePasswordFragment) }
        s.close()
        val result = kotlinx.coroutines.runBlocking { auth.signIn(RealAccounts.B_EMAIL, RealAccounts.B_NEW_PASSWORD) }
        org.junit.Assert.assertTrue("đăng nhập bằng mật khẩu mới thất bại: $result", result is com.aistudymentor.utils.AppResult.Success)
    }

    @javax.inject.Inject lateinit var auth: IAuthRepository

    /** Đăng nhập ⇒ Quên mật khẩu ⇒ gửi mã cho B ⇒ đọc OTP trong Gmail ⇒ nhập ⇒ màn Đặt mật khẩu mới. */
    private fun forgotUntilUpdatePassword(): ActivityScenario<MainActivity> {
        hilt.inject()
        val s: ActivityScenario<MainActivity> = UiFlows.launchLoggedOut()
        onView(withId(R.id.btnForgot)).perform(scrollTo(), click())
        waitUntil(5_000) { assertEquals(R.id.forgotPasswordFragment, destination(s)) }
        onView(withId(R.id.edtEmail)).perform(replaceText(RealAccounts.B_EMAIL))
        closeSoftKeyboard()
        onView(withId(R.id.btnSend)).perform(scrollTo(), click())
        waitUntil(30_000) { onView(withId(R.id.groupSent)).check(matches(isDisplayed())) }

        // Đọc mã trong Gmail rồi quay lại app (MainActivity singleTask ⇒ về đúng màn đang mở)
        GmailReader.openLatest("Reset|đặt lại|mật khẩu", query = "from:supabase reset")
        val code = GmailReader.readSixDigitCode()
        ActivityScenario.launch(MainActivity::class.java)
        waitUntil(10_000) { onView(withId(R.id.edtCode)).check(matches(isDisplayed())) }

        onView(withId(R.id.edtCode)).perform(replaceText(code))
        closeSoftKeyboard()
        onView(withId(R.id.btnVerify)).perform(scrollTo(), click())
        waitUntil(30_000) { assertEquals(R.id.updatePasswordFragment, destination(s)) }
        return s
    }
}
