package com.example.todoapplication.ui.screens

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.todoapplication.di.ServiceLocator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Khóa ứng dụng (mục 14 trong docs/DE-XUAT-BAO-MAT.md): khi bật trong Cài đặt, app đòi vân tay / khuôn mặt /
 * mã khóa màn hình lúc mở và khi quay lại sau hơn [RELOCK_AFTER_MS] ở nền.
 *
 * Đây là khóa ở giao diện; dữ liệu trên đĩa được bảo vệ riêng (SQLCipher, mục 15). Trạng thái chỉ nằm trong bộ
 * nhớ: tiến trình bị hệ điều hành dọn thì lần mở sau khóa lại.
 */
object AppLock {
    const val RELOCK_AFTER_MS = 30_000L

    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    private var started = false
    private var backgroundedAt: Long? = null

    /** Activity hiện lên (ON_START). [now] dùng đồng hồ từ lúc khởi động máy: chỉnh giờ hệ thống không qua mặt được. */
    fun onStart(enabled: Boolean, now: Long = SystemClock.elapsedRealtime()) {
        if (!enabled) {
            _locked.value = false
        } else {
            val awayTooLong = backgroundedAt?.let { now - it > RELOCK_AFTER_MS } ?: false
            if (!started || awayTooLong) _locked.value = true
        }
        started = true
        backgroundedAt = null
    }

    /** Activity khuất (ON_STOP). */
    fun onStop(now: Long = SystemClock.elapsedRealtime()) {
        backgroundedAt = now
    }

    fun unlock() {
        _locked.value = false
    }

    /** Đưa về trạng thái lúc tiến trình mới chạy (dùng trong test). */
    internal fun reset() {
        _locked.value = false
        started = false
        backgroundedAt = null
    }

    /** Khóa đang có hiệu lực: nơi hiện việc NGOÀI app (thông báo, widget) phải ẩn nội dung. */
    fun hidesContent(enabled: Boolean, loggedIn: Boolean): Boolean = enabled && loggedIn

    fun hidesContent(): Boolean =
        hidesContent(ServiceLocator.localPrefs.appLockEnabled.value, ServiceLocator.sessionManager.isLoggedIn())

    /** Máy có mã khóa màn hình (PIN/mẫu/mật khẩu) không. Không có thì không bật được khóa ứng dụng. */
    fun isDeviceSecure(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    // BIOMETRIC_STRONG kèm DEVICE_CREDENTIAL không được hỗ trợ trên API 29
    private val authenticators: Int
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) BIOMETRIC_STRONG or DEVICE_CREDENTIAL
        else BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    /**
     * Hiện hộp xác thực của hệ thống. [onError] nhận null khi người dùng tự hủy (không cần báo gì).
     */
    fun authenticate(activity: FragmentActivity, title: String, onSuccess: () -> Unit, onError: (String?) -> Unit) {
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    val cancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_CANCELED
                    onError(if (cancelled) null else errString.toString())
                }
            }
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setAllowedAuthenticators(authenticators)
                .build()
        )
    }
}

/**
 * Màn hiện khi app đang khóa. MainActivity KHÔNG dựng nội dung app trong lúc này, nên không có hộp thoại hay
 * bottom sheet nào (vốn là cửa sổ riêng) nổi lên trên được.
 */
@Composable
fun LockScreen(onLogout: () -> Unit) {
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }

    fun authenticate() {
        // Người dùng đã gỡ mã khóa của máy: không còn gì để xác thực, đừng nhốt họ ở ngoài
        if (!AppLock.isDeviceSecure(context)) {
            AppLock.unlock()
            return
        }
        val activity = context as? FragmentActivity ?: return
        error = null
        AppLock.authenticate(activity, "Mở khóa TaskFlow", onSuccess = AppLock::unlock, onError = { error = it })
    }

    // Tự hỏi một lần khi màn khóa xuất hiện; hủy thì chờ người dùng bấm "Mở khóa" (không hỏi lặp lại)
    LaunchedEffect(Unit) { authenticate() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(16.dp))
        Text("Ứng dụng đang khóa", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurface)
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(24.dp))
        Button(onClick = { authenticate() }) { Text("Mở khóa") }
        Spacer(Modifier.height(8.dp))
        // Lối thoát khi không xác thực được: đăng xuất xóa dữ liệu trên máy nên không làm lộ gì
        TextButton(onClick = onLogout) { Text("Đăng xuất") }
    }
}
