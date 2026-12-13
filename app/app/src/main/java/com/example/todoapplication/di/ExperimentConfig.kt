package com.example.todoapplication.di

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Hai chế độ thực nghiệm A/B Testing:
 * - [BASELINE]: hành vi gốc (WorkManager REPLACE cố định 1s, push tuần tự 1-1, không checkpoint/jitter, pool mặc định).
 * - [PROPOSED]: tối ưu toàn diện (Coalescing + Micro-batching, Room Checkpointing + Adaptive Backoff/Jitter + 429, limitedParallelism + Main-safe).
 */
enum class SchedulingMode {
    BASELINE,
    PROPOSED
}

/**
 * Feature Flag trung tâm cho thực nghiệm. Hỗ trợ:
 * 1. Bật/tắt trực tiếp trên UI (SettingsScreen) và lưu qua SharedPreferences.
 * 2. Ghi đè tạm thời qua Intent extra (`--es experiment_mode BASELINE|PROPOSED`) khi chạy `adb` hoặc Jetpack Macrobenchmark.
 */
object ExperimentConfig {
    private const val PREFS_NAME = "experiment_flags"
    private const val KEY_MODE = "scheduling_mode"
    const val EXTRA_EXPERIMENT_MODE = "experiment_mode"

    private var prefs: SharedPreferences? = null
    private val _mode = MutableStateFlow(SchedulingMode.PROPOSED)
    val mode: StateFlow<SchedulingMode> = _mode.asStateFlow()

    val isProposed: Boolean get() = _mode.value == SchedulingMode.PROPOSED
    val useCoalescingAndMicroBatching: Boolean get() = isProposed
    val useCheckpointingAndAdaptiveRetry: Boolean get() = isProposed
    val useLimitedParallelism: Boolean get() = isProposed

    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        val saved = sp.getString(KEY_MODE, SchedulingMode.PROPOSED.name)
        _mode.value = runCatching { SchedulingMode.valueOf(saved ?: SchedulingMode.PROPOSED.name) }
            .getOrDefault(SchedulingMode.PROPOSED)
    }

    fun setMode(mode: SchedulingMode, persist: Boolean = true) {
        _mode.value = mode
        if (persist) {
            prefs?.edit()?.putString(KEY_MODE, mode.name)?.apply()
        }
    }

    /** Cho phép Benchmark / adb shell am start ép chế độ mà không ghi đè lựa chọn lâu dài của user. */
    fun applyIntentExtras(intent: Intent?) {
        val raw = intent?.getStringExtra(EXTRA_EXPERIMENT_MODE)?.trim()?.uppercase() ?: return
        val parsed = runCatching { SchedulingMode.valueOf(raw) }.getOrNull() ?: return
        setMode(parsed, persist = false)
    }
}
