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
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * Single Activity: NavHost + BottomNav (06, Mục 7.2).
 * - Màn đầu do [MainViewModel] quyết định (Chào mừng / ProfileSetup / Home); giữ splash tới khi biết.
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
            insets
        }

        navController = (supportFragmentManager.findFragmentById(R.id.navHostFragment) as NavHostFragment).navController

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.destination.filterNotNull().collect { open(it) }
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

    /** Mở màn [destination]: lần đầu thì gắn nav graph với màn đó làm điểm bắt đầu; sau đó thì xóa back stack rồi chuyển. */
    private fun open(destination: StartDestination) {
        val targetId = idOf(destination)

        if (!graphReady) {
            // Điểm bắt đầu = màn đã điều hướng trước đó (nếu Activity tạo lại do xoay máy) ⇒ NavController khôi phục đúng back stack
            val startId = viewModel.handledDestination?.let { idOf(it) } ?: targetId
            navController.setGraph(navController.navInflater.inflate(R.navigation.nav_main).apply { setStartDestination(startId) }, null)
            binding.bottomNav.setupWithNavController(navController)
            navController.addOnDestinationChangedListener { _, dest, _ ->
                binding.bottomNav.isVisible = dest.id in topLevelDestinations
            }
            graphReady = true
            if (viewModel.handledDestination == null) viewModel.handledDestination = destination
        }

        if (destination != viewModel.handledDestination) {
            navController.navigate(targetId, null, navOptions { popUpTo(navController.graph.id) { inclusive = true } })
            viewModel.handledDestination = destination
        }
        openPasswordRecoveryIfReady()
    }

    /** Màn [StartDestination] ⇒ id destination trong `nav_main.xml`. */
    private fun idOf(destination: StartDestination) = when (destination) {
        StartDestination.LOGIN -> R.id.welcomeFragment
        StartDestination.PROFILE_SETUP -> R.id.profileSetupFragment
        StartDestination.HOME -> R.id.homeFragment
    }
}
