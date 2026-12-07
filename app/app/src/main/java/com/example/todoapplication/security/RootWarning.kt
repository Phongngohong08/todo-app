package com.example.todoapplication.security

import android.content.Context
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.scottyab.rootbeer.RootBeer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Cảnh báo thiết bị đã root (mục 17 trong docs/DE-XUAT-BAO-MAT.md). CHỈ cảnh báo, không chặn gì: kiểm tra phía
 * client luôn vượt qua được, nên đây không phải lớp bảo vệ, chỉ để người dùng biết rủi ro.
 */
object RootWarningPolicy {
    private const val PREFS = "todo_security"
    private const val KEY_ACKNOWLEDGED = "root_warning_acknowledged"

    /** Chỉ cảnh báo khi phát hiện root và người dùng chưa bấm "Đã hiểu" trên máy này. */
    fun shouldWarn(acknowledged: Boolean, isRooted: () -> Boolean): Boolean =
        !acknowledged && runCatching(isRooted).getOrDefault(false) // dò lỗi thì im lặng, không làm phiền

    suspend fun shouldWarn(context: Context): Boolean = withContext(Dispatchers.IO) {
        // RootBeer đọc file hệ thống nên chạy ngoài luồng giao diện
        shouldWarn(prefs(context).getBoolean(KEY_ACKNOWLEDGED, false)) { RootBeer(context).isRooted }
    }

    fun acknowledge(context: Context) {
        prefs(context).edit().putBoolean(KEY_ACKNOWLEDGED, true).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

@Composable
fun RootWarning() {
    val context = LocalContext.current.applicationContext
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { show = RootWarningPolicy.shouldWarn(context) }
    if (!show) return

    AlertDialog(
        onDismissRequest = { show = false },
        title = { Text("Thiết bị có dấu hiệu đã root", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Text(
                "Trên thiết bị đã root, ứng dụng khác có thể đọc dữ liệu của TaskFlow. " +
                    "Bạn vẫn dùng được bình thường, nhưng nên cân nhắc khi lưu thông tin nhạy cảm.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            TextButton(onClick = {
                RootWarningPolicy.acknowledge(context)
                show = false
            }) { Text("Đã hiểu", color = MaterialTheme.colorScheme.primary) }
        },
        containerColor = MaterialTheme.colorScheme.surface
    )
}
