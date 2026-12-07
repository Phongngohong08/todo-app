package com.example.todoapplication

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import android.view.animation.DecelerateInterpolator
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.todoapplication.data.local.DatabaseEncryption
import com.example.todoapplication.data.repository.SessionEvents
import com.example.todoapplication.di.ServiceLocator
import com.example.todoapplication.security.RootWarning
import com.example.todoapplication.ui.navigation.AppIntents
import com.example.todoapplication.ui.navigation.PendingLink
import com.example.todoapplication.ui.navigation.QuickCreateRequest
import com.example.todoapplication.ui.navigation.Screen
import com.example.todoapplication.ui.screens.*
import com.example.todoapplication.ui.theme.TodoApplicationTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * [TẦNG UI · ĐIỂM VÀO] Activity duy nhất của app (kiến trúc single-activity).
 * Nhiệm vụ: dựng cây UI bằng Compose và đóng vai "router" (NavHost) chuyển giữa các màn.
 * Cũng là nơi nhận "đường dẫn" từ ngoài app: bấm thông báo, widget, app shortcut, chia sẻ từ app khác.
 */
// FragmentActivity (không phải ComponentActivity): BiometricPrompt của khóa ứng dụng yêu cầu
class MainActivity : FragmentActivity() {

    /** Yêu cầu điều hướng từ Intent (onCreate / onNewIntent) chờ NavHost xử lý. */
    private val pendingLink = MutableStateFlow<PendingLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Màn khởi động: phải gọi TRƯỚC super.onCreate. Hệ thống hiện nền thương hiệu + icon có animation
        // ngay khi bấm icon app (trước cả khi Compose vẽ khung hình đầu), rồi tự chuyển sang theme chính.
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        splashScreen.setOnExitAnimationListener { splash ->
            // Chỉ khi launcher mở app thì màn khởi động mới có icon. Mở từ thông báo, Cài đặt, ứng dụng khác...
            // thì Android dùng màn chỉ có màu nền, và getter iconView của core-splashscreen 1.0.1 ném
            // NullPointerException (`platformView.iconView!!`). Icon chỉ là hiệu ứng phụ nên bỏ qua khi không có,
            // vẫn chạy phần mờ dần bên dưới để màn khởi động được gỡ.
            try {
                splash.iconView.animate()
                    .scaleX(1.2f).scaleY(1.2f)
                    .setDuration(SPLASH_EXIT_MS)
                    .start()
            } catch (e: NullPointerException) {
                // không có icon
            }
            splash.view.animate()
                .alpha(0f)
                .setDuration(SPLASH_EXIT_MS)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction { splash.remove() }
                .start()
        }
        // Bật khóa ứng dụng thì chặn ảnh thu nhỏ trong Recents và chụp màn hình (đổi cài đặt là áp ngay)
        lifecycleScope.launch {
            ServiceLocator.localPrefs.appLockEnabled.collect { locked ->
                if (locked) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }

        // Chỉ xử lý Intent lúc mở lần đầu (không phải khi hệ thống tạo lại Activity sau xoay màn)
        if (savedInstanceState == null) pendingLink.value = PendingLink.from(intent)

        enableEdgeToEdge()
        setContent {
            TodoApplicationTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val navController = rememberNavController()
                    val sessionManager = ServiceLocator.sessionManager
                    // Quyền thông báo KHÔNG xin ở đây nữa: xin đúng lúc người dùng đặt nhắc việc
                    // (xem rememberNotificationPermissionRequest).

                    // Database bị tạo lại vì mất khóa mã hóa → nói cho người dùng biết (một lần)
                    val appContext = LocalContext.current.applicationContext
                    LaunchedEffect(Unit) {
                        // Mở database ở luồng nền trước: chỉ sau khi mở mới biết nó có phải tạo lại hay không
                        val wasReset = withContext(Dispatchers.IO) {
                            ServiceLocator.database.openHelper.writableDatabase
                            DatabaseEncryption.consumeResetNotice(appContext)
                        }
                        if (wasReset) {
                            Toast.makeText(
                                appContext,
                                "Dữ liệu trên máy không đọc được nên đã tạo lại. Công việc đã đồng bộ sẽ được tải về; thay đổi chưa gửi bị mất.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }

                    // Mỗi lần app trở lại màn hình (ON_START): kéo thay đổi từ thiết bị khác, đẩy thay đổi còn tồn đọng
                    LifecycleEventEffect(Lifecycle.Event.ON_START) {
                        if (sessionManager.isLoggedIn()) ServiceLocator.syncController.requestSync()
                    }

                    val appLocked by AppLock.locked.collectAsStateWithLifecycle()

                    // Khi phiên hết hiệu lực (refresh thất bại), đưa người dùng về màn Login và xóa backstack
                    LaunchedEffect(Unit) {
                        SessionEvents.forcedLogout.collect {
                            // Đang khóa thì NavHost chưa dựng: chỉ mở khóa (dữ liệu đã bị xóa), việc điều hướng
                            // làm ở khối bên dưới sau khi NavHost có mặt
                            if (AppLock.locked.value) AppLock.unlock() else goToLogin(navController)
                        }
                    }

                    // Chọn màn bắt đầu MỘT lần (remember): đăng xuất sau đó đã tự điều hướng về Login,
                    // không để startDestination của NavHost đổi giữa chừng khi recompose.
                    val startDestination = remember {
                        if (sessionManager.isLoggedIn()) Screen.Today.route else Screen.Login.route
                    }

                    // Giữ trạng thái giao diện (vị trí cuộn, ô đang nhập kiểu rememberSaveable) qua lúc khóa
                    val contentState = rememberSaveableStateHolder()

                    // Đang khóa: CHỈ có màn khóa. Không dựng NavHost thì không nội dung, hộp thoại hay đường dẫn nào
                    // (thông báo, chia sẻ, shortcut) hiện ra được trước khi xác thực
                    if (appLocked) {
                        LockScreen(onLogout = {
                            ServiceLocator.authRepository.logout()
                            AppLock.unlock()
                        })
                        return@Surface
                    }

                    contentState.SaveableStateProvider("noi-dung") {
                        // Thiết bị đã root: cảnh báo một lần, không chặn
                        RootWarning()

                        // NavHost = "bảng định tuyến": route nào → hiển thị Composable nào (như router ở backend)
                        NavHost(navController = navController, startDestination = startDestination) {
                            composable(Screen.Login.route) { LoginScreen(navController) }
                            composable(Screen.Register.route) { RegisterScreen(navController) }

                            composable(Screen.Today.route) { TodayScreen(navController) }
                            composable(Screen.TaskList.route) { TaskListScreen(navController) }
                            composable(Screen.Calendar.route) { CalendarScreen(navController) }
                            composable(Screen.Stats.route) { StatsScreen(navController) }

                            composable(
                                route = Screen.TaskDetail.route,
                                arguments = listOf(navArgument("taskId") { type = NavType.StringType })
                            ) { backStackEntry ->
                                val taskId = backStackEntry.arguments?.getString("taskId") ?: "new"
                                TaskDetailScreen(navController, taskId)
                            }
                            composable(
                                route = Screen.AICoach.route,
                                arguments = listOf(navArgument("prompt") { type = NavType.StringType; nullable = true; defaultValue = null })
                            ) { entry ->
                                AICoachScreen(navController, initialPrompt = entry.arguments?.getString("prompt"))
                            }
                            composable(
                                route = Screen.Focus.route,
                                arguments = listOf(navArgument("taskId") { type = NavType.StringType; nullable = true; defaultValue = null })
                            ) { entry ->
                                FocusScreen(navController, entry.arguments?.getString("taskId"))
                            }
                            composable(Screen.WeeklyReview.route) { WeeklyReviewScreen(navController) }
                            composable(Screen.History.route) { HistoryScreen(navController) }
                            composable(Screen.Trash.route) { TrashScreen(navController) }
                            composable(Screen.Settings.route) { SettingsScreen(navController) }
                            composable(Screen.Templates.route) { TemplatesScreen(navController) }
                        }

                        // Phiên đã mất trong lúc khóa (đăng xuất ở màn khóa, refresh bị từ chối) → về màn đăng nhập
                        LaunchedEffect(Unit) {
                            val route = navController.currentDestination?.route
                            if (!sessionManager.isLoggedIn() && route != Screen.Login.route && route != Screen.Register.route) {
                                goToLogin(navController)
                            }
                        }

                        // Đường dẫn từ ngoài app → điều hướng (chỉ khi đã đăng nhập; đang khóa thì chờ mở khóa)
                        val link by pendingLink.collectAsStateWithLifecycle()
                        LaunchedEffect(link) {
                            val l = link ?: return@LaunchedEffect
                            pendingLink.value = null
                            if (sessionManager.isLoggedIn()) handleLink(navController, l)
                        }
                    }
                }
            }
        }
    }

    // Quyết định khóa ngay ở onStart (trước khung hình đầu) để nội dung không lộ ra chớp nhoáng
    override fun onStart() {
        super.onStart()
        AppLock.onStart(enabled = AppLock.hidesContent())
    }

    override fun onStop() {
        super.onStop()
        // Xoay màn hình cũng đi qua onStop, nhưng onStart ngay sau đó nên không bị khóa lại
        AppLock.onStop()
    }

    private fun goToLogin(nav: NavController) = nav.navigate(Screen.Login.route) {
        popUpTo(nav.graph.id) { inclusive = true }
        launchSingleTop = true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingLink.value = PendingLink.from(intent)
    }

    private fun handleLink(nav: NavController, link: PendingLink) {
        fun goToday() = nav.navigate(Screen.Today.route) {
            popUpTo(nav.graph.id) { inclusive = true }
            launchSingleTop = true
        }
        when (link) {
            is PendingLink.SharedText -> {
                QuickCreateRequest.pending.value = link.text
                goToday()
            }
            is PendingLink.Open -> when (val target = link.target) {
                AppIntents.OPEN_TODAY -> goToday()
                AppIntents.OPEN_ADD -> {
                    QuickCreateRequest.pending.value = ""
                    goToday()
                }
                AppIntents.OPEN_REVIEW -> nav.navigate(Screen.WeeklyReview.route) { launchSingleTop = true }
                AppIntents.OPEN_FOCUS -> nav.navigate(Screen.Focus.createRoute()) { launchSingleTop = true }
                else -> AppIntents.taskIdOf(target)?.let { nav.navigate(Screen.TaskDetail.createRoute(it)) }
            }
        }
    }

    private companion object {
        const val SPLASH_EXIT_MS = 300L
    }
}
