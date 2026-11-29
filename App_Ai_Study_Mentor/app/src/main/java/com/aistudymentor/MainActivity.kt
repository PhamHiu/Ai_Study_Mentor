package com.aistudymentor

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.navOptions
import androidx.navigation.ui.setupWithNavController
import com.aistudymentor.databinding.ActivityMainBinding
import com.aistudymentor.usecase.auth.StartDestination
import com.aistudymentor.utils.RewardTheme
import com.aistudymentor.ui.theme.styleRes
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * Single Activity: NavHost + BottomNav (06, Mục 7.2).
 * - Mở app luôn vào splash động ([R.id.welcomeFragment]); hết splash VÀ biết màn đích thì chuyển
 *   (Đăng nhập / ProfileSetup / Home do [MainViewModel] quyết định), xóa splash khỏi back stack.
 * - BottomNav chỉ hiện ở 5 tab chính, ẩn ở các màn tài khoản, ProfileSetup và các màn con.
 * - Nhận deep link `aistudymentor://login-callback` (launchMode singleTask ⇒ về [onNewIntent]).
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private val viewModel: MainViewModel by viewModels()
    private lateinit var binding: ActivityMainBinding
    private lateinit var navController: NavController

    /** Đã gắn nav graph cho Activity này chưa (Activity mới sau khi xoay máy phải gắn lại). */
    private var graphReady = false

    // D/F35: Activity mới dùng theme đã tải; recreate giữ ViewModel/back stack/view state.
    private var activeTheme = RewardTheme.DEFAULT
    private var themeRecreationRequested = false

    private val topLevelDestinations = setOf(
        R.id.homeFragment, R.id.historyFragment, R.id.chatFragment,
        R.id.gameListFragment, R.id.progressFragment
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        // D/F35: chờ theme đầu tiên rồi mới inflate. Recreate trước frame đầu có thể
        // giữ splash vô hạn khi preference trả theme khác mặc định sau onCreate.
        installSplashScreen().setKeepOnScreenCondition { !graphReady }

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // ViewModel sống qua recreate/xoay máy: tạo container ngay để khôi phục Fragment.
        viewModel.theme.value?.let(::createContent)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.theme.filterNotNull().collect { selected ->
                    if (!::binding.isInitialized) {
                        createContent(selected)
                    } else if (selected != activeTheme && !themeRecreationRequested) {
                        themeRecreationRequested = true
                        recreate()
                    }
                }
            }
        }

        if (savedInstanceState == null) handleDeeplink(intent)   // app mở lần đầu từ deep link
    }

    /** Áp dụng theme đã đọc trước khi tạo view; các lần đổi sau dùng recreate để giữ state. */
    private fun createContent(theme: RewardTheme) {
        activeTheme = theme
        setTheme(theme.styleRes)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, 0)
            binding.bottomNav.setPadding(0, 0, 0, bars.bottom)
            ViewCompat.dispatchApplyWindowInsets(binding.navHostFragment, insets)
            insets
        }

        navController = (supportFragmentManager.findFragmentById(R.id.navHostFragment) as NavHostFragment).navController
        // Điểm bắt đầu: splash; Activity tạo lại (xoay máy) sau khi đã rời splash ⇒ màn đã điều hướng trước đó
        setUpGraph(viewModel.handledDestination?.let { idOf(it) } ?: R.id.welcomeFragment)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(viewModel.destination.filterNotNull(), viewModel.splashDone.filter { it }) { dest, _ -> dest }
                    .collect { open(it) }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.deeplinkError.collect { Toast.makeText(this@MainActivity, it, Toast.LENGTH_LONG).show() }
            }
        }

    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeeplink(intent)
    }

    private fun handleDeeplink(intent: Intent) {
        viewModel.handleDeeplink(intent)
        openPasswordRecoveryIfReady()
    }

    /** Mở màn Đặt mật khẩu mới khi đã xác thực mã OTP / mở link recovery VÀ phiên đã đăng nhập xong. */
    private fun openPasswordRecoveryIfReady() {
        val loggedIn = viewModel.handledDestination.let { it != null && it != StartDestination.LOGIN }
        // Chỉ "tiêu" cờ khi đã sẵn sàng điều hướng (thứ tự && quan trọng)
        if (graphReady && loggedIn && viewModel.consumePasswordRecovery()) {
            navController.navigate(R.id.updatePasswordFragment)
        }
    }

    /** Màn Khởi động + xác thực + thiết lập hồ sơ: nền riêng, không hiện ảnh nền chung của app. */
    private val authDestinations = setOf(
        R.id.welcomeFragment, R.id.loginFragment, R.id.registerFragment,
        R.id.forgotPasswordFragment, R.id.updatePasswordFragment, R.id.profileSetupFragment
    )

    /** Gắn nav graph với [startId] làm điểm bắt đầu (NavController tự khôi phục back stack khi Activity tạo lại). */
    private fun setUpGraph(startId: Int) {
        navController.setGraph(navController.navInflater.inflate(R.navigation.nav_main).apply { setStartDestination(startId) }, null)
        if (startId == R.id.welcomeFragment) viewModel.startSplashTimer()   // đếm giờ splash từ lúc màn splash được dựng
        binding.bottomNav.setupWithNavController(navController)
        binding.bottomNav.setOnItemSelectedListener { item ->
            if (item.itemId == R.id.chatFragment && navController.currentDestination?.id != R.id.chatFragment) {
                // Chạy trọn vẹn hoạt họa vòm đèn vàng trượt vào tab Hỏi AI & bật nảy icon trước khi mở màn Chat
                binding.bottomNav.showSpotlight(R.id.chatFragment, animate = true, popIcon = true)
                binding.bottomNav.postDelayed({
                    if (!isDestroyed && navController.currentDestination?.id != R.id.chatFragment) {
                        androidx.navigation.ui.NavigationUI.onNavDestinationSelected(item, navController)
                    }
                }, 400L)
                true
            } else {
                val handled = androidx.navigation.ui.NavigationUI.onNavDestinationSelected(item, navController)
                if (handled) {
                    binding.bottomNav.showSpotlight(item.itemId, animate = true, popIcon = true)
                }
                handled
            }
        }
        navController.addOnDestinationChangedListener { _, dest, _ ->
            // Màn Chat cần chỗ cho ô soạn tin ⇒ ẩn thanh điều hướng (quay lại bằng nút Back trên thanh tiêu đề)
            val wasVisible = binding.bottomNav.isVisible
            binding.bottomNav.isVisible = dest.id in topLevelDestinations && dest.id != R.id.chatFragment
            if (binding.bottomNav.isVisible) binding.bottomNav.showSpotlight(dest.id, animate = wasVisible)
            // Ảnh nền chung chỉ ở màn trong app (màn Khởi động / xác thực có nền riêng — hiện ảnh này sẽ thấy nháy)
            binding.imgAppBackground.isVisible = dest.id !in authDestinations
        }
        graphReady = true
    }

    /** Chuyển sang màn [destination] (lần đầu: rời splash), xóa back stack. Màn đó đang mở rồi thì thôi. */
    private fun open(destination: StartDestination) {
        if (destination != viewModel.handledDestination) {
            navController.navigate(idOf(destination), null, navOptions { popUpTo(navController.graph.id) { inclusive = true } })
            viewModel.handledDestination = destination
        }
        openPasswordRecoveryIfReady()
    }

    /** Màn [StartDestination] ⇒ id destination trong `nav_main.xml`. */
    private fun idOf(destination: StartDestination) = when (destination) {
        StartDestination.LOGIN -> R.id.loginFragment
        StartDestination.PROFILE_SETUP -> R.id.profileSetupFragment
        StartDestination.HOME -> R.id.homeFragment
    }
}
