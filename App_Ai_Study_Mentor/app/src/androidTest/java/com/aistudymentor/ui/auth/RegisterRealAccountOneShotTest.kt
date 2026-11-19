package com.aistudymentor.ui.auth

import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import javax.inject.Singleton

/**
 * Module 03 — E2E 1 LẦN bằng Supabase THẬT: tạo tài khoản B qua giao diện.
 * Supabase BẬT xác nhận email (chủ dự án xác nhận) ⇒ thẻ "Kiểm tra email" ⇒ mở Gmail trên emulator, bấm liên kết
 * xác nhận ⇒ quay về app ở màn Đăng nhập ⇒ đăng nhập B ⇒ Thiết lập hồ sơ.
 * Tách 2 bước (mỗi bước chạy 1 lần, theo thứ tự): step1 đăng ký; step2 xác nhận email + đăng nhập.
 * Lưu ý (2026-11-20): email xác nhận của Supabase rơi vào thư mục SPAM của Gmail ⇒ GmailReader phải tìm cả Spam
 * (lần chạy đầu: step1 pass; bước xác nhận do chủ dự án bấm tay, đăng nhập B ⇒ Thiết lập hồ sơ kiểm tay).
 * Chạy: -Pandroid.testInstrumentationRunnerArguments.oneShot=true -P...class=<lớp này>#<tên bước>
 */
@HiltAndroidTest
@UninstallModules(AuthModule::class)
class RegisterRealAccountOneShotTest {

    @Module
    @InstallIn(SingletonComponent::class)
    object RealAuthModule {
        @Provides @Singleton
        fun auth(real: AuthRepositoryImpl): IAuthRepository = real
    }

    @get:Rule val hilt = HiltAndroidRule(this)

    /** Bước 1: đăng ký B qua giao diện ⇒ thẻ "Kiểm tra email" (chưa đăng nhập được). */
    @Test fun step1_createAccountB() {
        assumeOneShotRun()
        val s: ActivityScenario<MainActivity> = UiFlows.launchLoggedOut()
        onView(withId(R.id.btnRegister)).perform(scrollTo(), click())
        waitUntil(5_000) { assertEquals(R.id.registerFragment, destination(s)) }

        onView(withId(R.id.edtName)).perform(replaceText("Hiếu B"))
        onView(withId(R.id.edtEmail)).perform(replaceText(RealAccounts.B_EMAIL))
        onView(withId(R.id.edtPassword)).perform(replaceText(RealAccounts.B_PASSWORD))
        onView(withId(R.id.edtConfirm)).perform(replaceText(RealAccounts.B_PASSWORD))
        onView(withId(R.id.cbTerms)).perform(scrollTo(), click())
        closeSoftKeyboard()
        onView(withId(R.id.btnRegister)).perform(scrollTo(), click())

        // Phải hiện thẻ "Kiểm tra email" (chưa đăng nhập được khi chưa xác nhận)
        waitUntil(30_000) {
            var checkEmailShown = false
            s.onActivity { checkEmailShown = it.findViewById<android.view.View>(R.id.groupCheckEmail)?.isShown == true }
            assertTrue("chưa hiện thẻ Kiểm tra email", checkEmailShown)
        }
        s.close()
    }

    /** Bước 2: vào Gmail bấm liên kết xác nhận ⇒ quay về Đăng nhập ⇒ đăng nhập B ⇒ Thiết lập hồ sơ. */
    @Test fun step2_confirmEmailInGmail_thenLoginB() {
        assumeOneShotRun()
        GmailReader.openLatest("Confirm|xác nhận")
        GmailReader.clickLink("Confirm|xác nhận")
        Thread.sleep(5_000)

        // Quay về app ⇒ màn Đăng nhập ⇒ đăng nhập B (đã xác nhận email) ⇒ Thiết lập hồ sơ
        val again = ActivityScenario.launch(MainActivity::class.java)
        UiFlows.waitPastSplash(again)
        assertEquals("sau khi xác nhận email phải về màn Đăng nhập", R.id.loginFragment, destination(again))
        UiFlows.login(RealAccounts.B_EMAIL, RealAccounts.B_PASSWORD)
        waitUntil(60_000) {
            var err: CharSequence? = null
            again.onActivity { err = it.findViewById<com.google.android.material.textfield.TextInputLayout>(R.id.tilPassword)?.error }
            assertEquals("lỗi đăng nhập: $err", R.id.profileSetupFragment, destination(again))
        }
        again.close()
    }
}
