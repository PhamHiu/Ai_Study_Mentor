package com.aistudymentor.ui.auth

import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.hasFocus
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.aistudymentor.R
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.di.AuthModule
import com.aistudymentor.testing.TestAuthRepository
import com.aistudymentor.testing.launchFragmentInHiltContainer
import com.aistudymentor.testing.waitUntil
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.google.android.material.textfield.TextInputLayout
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Module 02 — integration: LoginFragment + ViewModel + UseCase thật, Supabase thay bằng TestAuthRepository. */
@HiltAndroidTest
@UninstallModules(AuthModule::class)
class LoginFragmentTest {

    @get:Rule val hilt = HiltAndroidRule(this)
    private val fake = TestAuthRepository()
    @BindValue @JvmField val auth: IAuthRepository = fake

    private fun errorOf(scenario: androidx.test.core.app.ActivityScenario<*>, id: Int): CharSequence? {
        var e: CharSequence? = null
        scenario.onActivity { e = it.findViewById<TextInputLayout>(id).error }
        return e
    }

    private fun tapLogin() {
        closeSoftKeyboard()
        onView(withId(R.id.btnLogin)).perform(scrollTo(), click())
    }

    @Test fun noBackButton_onRootScreen() {
        val (scenario, _) = launchFragmentInHiltContainer<LoginFragment>(R.id.loginFragment)
        onView(withId(R.id.btnBack)).check(doesNotExist())
        scenario.close()
    }

    @Test fun emptyForm_showsEmailErrorUnderEmail_focusesIt_andDoesNotCallSupabase() {
        val (scenario, _) = launchFragmentInHiltContainer<LoginFragment>(R.id.loginFragment)
        tapLogin()
        assertEquals("Vui lòng nhập email.", errorOf(scenario, R.id.tilEmail))
        assertNull(errorOf(scenario, R.id.tilPassword))
        onView(withId(R.id.edtEmail)).check(matches(hasFocus()))
        assertTrue(fake.calls.isEmpty())
        scenario.close()
    }

    @Test fun invalidEmail_thenEmptyPassword_movesErrorToTheRightField() {
        val (scenario, _) = launchFragmentInHiltContainer<LoginFragment>(R.id.loginFragment)
        onView(withId(R.id.edtEmail)).perform(replaceText("abc"))
        tapLogin()
        assertEquals("Email chưa đúng định dạng.", errorOf(scenario, R.id.tilEmail))
        onView(withId(R.id.edtEmail)).perform(replaceText("a@b.vn"))
        tapLogin()
        assertNull(errorOf(scenario, R.id.tilEmail))
        assertEquals("Vui lòng nhập mật khẩu.", errorOf(scenario, R.id.tilPassword))
        assertTrue(fake.calls.isEmpty())
        scenario.close()
    }

    @Test fun wrongPassword_showsServerErrorUnderPassword_andKeepsEmail() {
        fake.signInResult = AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Email hoặc mật khẩu không đúng")
        val (scenario, _) = launchFragmentInHiltContainer<LoginFragment>(R.id.loginFragment)
        onView(withId(R.id.edtEmail)).perform(replaceText("a@b.vn"))
        onView(withId(R.id.edtPassword)).perform(replaceText("sai-mat-khau"))
        tapLogin()
        waitUntil(3_000) { assertEquals("Email hoặc mật khẩu không đúng", errorOf(scenario, R.id.tilPassword)) }
        onView(withId(R.id.edtEmail)).check(matches(withText("a@b.vn")))
        assertEquals(listOf("signIn:a@b.vn"), fake.calls)
        scenario.close()
    }

    @Test fun forgotAndRegisterLinks_navigate() {
        val (scenario, nav) = launchFragmentInHiltContainer<LoginFragment>(R.id.loginFragment)
        onView(withId(R.id.btnForgot)).perform(scrollTo(), click())
        assertEquals(R.id.forgotPasswordFragment, nav.currentDestination?.id)
        scenario.close()
        val (scenario2, nav2) = launchFragmentInHiltContainer<LoginFragment>(R.id.loginFragment)
        onView(withId(R.id.btnRegister)).perform(scrollTo(), click())
        assertEquals(R.id.registerFragment, nav2.currentDestination?.id)
        scenario2.close()
    }
}
