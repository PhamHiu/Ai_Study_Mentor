package com.aistudymentor.testing

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.fragment.app.Fragment
import androidx.navigation.Navigation
import androidx.navigation.testing.TestNavHostController
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.aistudymentor.R

/**
 * Mở Fragment `@AndroidEntryPoint` [F] trong [HiltTestActivity] kèm [TestNavHostController] đứng ở [destinationId].
 * Dùng cho integration test: Fragment + ViewModel + UseCase thật, chỉ thay Repository bằng bản giả qua Hilt.
 * @return scenario (đóng sau test) và navController để kiểm điều hướng.
 */
inline fun <reified F : Fragment> launchFragmentInHiltContainer(
    destinationId: Int,
    args: Bundle? = null,
    crossinline onFragment: (F) -> Unit = {}
): Pair<ActivityScenario<HiltTestActivity>, TestNavHostController> {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val intent = Intent.makeMainActivity(ComponentName(context, HiltTestActivity::class.java))
    val nav = TestNavHostController(context)
    val scenario = ActivityScenario.launch<HiltTestActivity>(intent)
    scenario.onActivity { activity ->
        nav.setGraph(R.navigation.nav_main)
        nav.setCurrentDestination(destinationId, args ?: Bundle())
        val fragment = activity.supportFragmentManager.fragmentFactory
            .instantiate(F::class.java.classLoader!!, F::class.java.name).apply { arguments = args }
        fragment.viewLifecycleOwnerLiveData.observeForever { owner ->
            if (owner != null) Navigation.setViewNavController(fragment.requireView(), nav)
        }
        activity.supportFragmentManager.beginTransaction()
            .add(android.R.id.content, fragment, "under_test")
            .commitNow()
        @Suppress("UNCHECKED_CAST")
        onFragment(fragment as F)
    }
    return scenario to nav
}
