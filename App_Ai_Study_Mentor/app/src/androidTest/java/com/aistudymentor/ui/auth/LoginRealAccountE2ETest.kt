package com.aistudymentor.ui.auth

import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.aistudymentor.MainActivity
import com.aistudymentor.R
import com.aistudymentor.data.repository.AuthRepositoryImpl
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.di.AuthModule
import com.aistudymentor.testing.RealAccounts
import com.aistudymentor.testing.UiFlows
import com.aistudymentor.testing.UiFlows.destination
import com.aistudymentor.testing.waitUntil
import com.google.android.material.textfield.TextInputLayout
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
 * Module 02 — E2E bằng Supabase THẬT, tài khoản A (cần mạng), đi hoàn toàn bằng giao diện.
 * Gồm cả luồng chuyển từ Module 01: đã đăng nhập ⇒ mở lại app ⇒ splash ⇒ màn đích.
 *
 * Đăng nhập lần đầu ⇒ Thiết lập hồ sơ nếu máy chưa có hồ sơ của A (máy mới cài; đồng bộ / server chưa làm nên không
 * kéo hồ sơ về), hoặc Home nếu Room còn hồ sơ của A (đăng xuất GIỮ Room — LogoutUseCase). Test chấp nhận cả 2.
 * Sau khi đã thiết lập, đăng xuất rồi đăng nhập lại cùng tài khoản ⇒ vào thẳng Home.
 * Màn Thiết lập hồ sơ không có nút đăng xuất ⇒ muốn đăng xuất phải hoàn tất thiết lập ⇒ Home ⇒ Cá nhân ⇒ Đăng xuất.
 */
@HiltAndroidTest
@UninstallModules(AuthModule::class)
class LoginRealAccountE2ETest {

    /** Luôn dùng Supabase thật, bất kể USE_FAKE_DATA trong local.properties. */
    @Module
    @InstallIn(SingletonComponent::class)
    object RealAuthModule {
        @Provides @Singleton
        fun auth(real: AuthRepositoryImpl): IAuthRepository = real
    }

    @get:Rule val hilt = HiltAndroidRule(this)

    @Test fun accountA_login_setup_reopen_logout_allThroughTheUi() {
        val first = UiFlows.launchLoggedOut()
        UiFlows.login(RealAccounts.A_EMAIL, RealAccounts.A_PASSWORD)
        // Máy chưa có hồ sơ của A ⇒ Thiết lập hồ sơ; còn hồ sơ (đăng xuất giữ Room) ⇒ Home
        var target: Int? = null
        waitUntil(30_000) {
            target = destination(first)
            assertTrue("đang ở $target", target == R.id.profileSetupFragment || target == R.id.homeFragment)
        }
        first.close()

        // Mở lại app: phiên còn ⇒ splash chạy trước rồi mới vào đúng màn đó
        val second = ActivityScenario.launch(MainActivity::class.java)
        assertEquals(R.id.welcomeFragment, destination(second))
        waitUntil(30_000) { assertEquals(target, destination(second)) }

        // (Nếu cần) hoàn tất thiết lập ⇒ Home ⇒ Cá nhân ⇒ Đăng xuất (đồng ý) ⇒ về Đăng nhập
        if (target == R.id.profileSetupFragment) UiFlows.completeProfileSetup(second)
        UiFlows.logoutFromProfile(second)
        assertEquals(R.id.loginFragment, destination(second))

        // Đăng nhập lại cùng tài khoản ⇒ hồ sơ vẫn còn trong Room ⇒ vào thẳng Home (không phải thiết lập lại)
        UiFlows.login(RealAccounts.A_EMAIL, RealAccounts.A_PASSWORD)
        waitUntil(30_000) { assertEquals(R.id.homeFragment, destination(second)) }
        second.close()
    }

    @Test fun accountA_wrongPassword_showsErrorUnderPassword_andKeepsEmail() {
        val s = UiFlows.launchLoggedOut()
        UiFlows.login(RealAccounts.A_EMAIL, "sai-mat-khau-1")
        waitUntil(30_000) {
            var err: CharSequence? = null
            s.onActivity { err = it.findViewById<TextInputLayout>(R.id.tilPassword).error }
            assertTrue("chưa có lỗi dưới ô mật khẩu", !err.isNullOrBlank())
        }
        onView(withId(R.id.edtEmail)).check(matches(withText(RealAccounts.A_EMAIL)))
        assertEquals(R.id.loginFragment, destination(s))
        s.close()
    }
}
