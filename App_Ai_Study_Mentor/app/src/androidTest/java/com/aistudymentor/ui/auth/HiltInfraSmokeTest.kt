package com.aistudymentor.ui.auth

import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import com.aistudymentor.R
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.di.AuthModule
import com.aistudymentor.testing.TestAuthRepository
import com.aistudymentor.testing.launchFragmentInHiltContainer
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import org.junit.Rule
import org.junit.Test

/** Module 0 — kiểm hạ tầng test: HiltTestRunner + HiltTestActivity + thay IAuthRepository bằng bản giả. */
@HiltAndroidTest
@UninstallModules(AuthModule::class)
class HiltInfraSmokeTest {

    @get:Rule val hilt = HiltAndroidRule(this)

    @BindValue @JvmField val auth: IAuthRepository = TestAuthRepository()

    @Test fun launchesHiltFragmentWithFakeAuth() {
        val (scenario, _) = launchFragmentInHiltContainer<LoginFragment>(R.id.loginFragment)
        onView(withId(R.id.btnLogin)).check(matches(isDisplayed()))
        scenario.close()
    }
}
