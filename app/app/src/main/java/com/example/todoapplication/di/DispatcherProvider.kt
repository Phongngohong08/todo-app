package com.example.todoapplication.di

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlin.coroutines.CoroutineContext

/**
 * Cung cấp các [CoroutineDispatcher] tách biệt theo vai trò để đảm bảo kiến trúc Main-safe
 * và kiểm soát mức độ song song (limitedParallelism), tránh tranh chấp CPU với Main/RenderThread.
 */
interface DispatcherProvider {
    val main: CoroutineDispatcher
    val io: CoroutineDispatcher
    val default: CoroutineDispatcher

    /** Pool giới hạn cho đồng bộ mạng / ghi DB hàng loạt ở nền. */
    val syncIo: CoroutineDispatcher

    /** Pool giới hạn cho nhóm/lọc/tính toán danh sách, giữ nhân CPU cho UI thread (< 16.6ms/frame). */
    val backgroundCompute: CoroutineDispatcher
}

/**
 * Tự động chuyển đổi giữa chế độ Baseline (không giới hạn thread pool) và Proposed
 * (áp dụng `limitedParallelism`) dựa trên [ExperimentConfig.useLimitedParallelism].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdaptiveDispatcherProvider(
    private val useLimitedParallelism: () -> Boolean = { ExperimentConfig.useLimitedParallelism }
) : DispatcherProvider {

    private val limitedSyncIo: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(SYNC_IO_PARALLELISM)
    private val limitedCompute: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(COMPUTE_PARALLELISM)

    override val main: CoroutineDispatcher = Dispatchers.Main.immediate
    override val io: CoroutineDispatcher = Dispatchers.IO
    override val default: CoroutineDispatcher = Dispatchers.Default

    override val syncIo: CoroutineDispatcher = ModeAwareDispatcher(
        limited = limitedSyncIo,
        unbounded = Dispatchers.IO,
        useLimited = useLimitedParallelism
    )

    override val backgroundCompute: CoroutineDispatcher = ModeAwareDispatcher(
        limited = limitedCompute,
        unbounded = Dispatchers.Default,
        useLimited = useLimitedParallelism
    )

    private class ModeAwareDispatcher(
        private val limited: CoroutineDispatcher,
        private val unbounded: CoroutineDispatcher,
        private val useLimited: () -> Boolean
    ) : CoroutineDispatcher() {
        private fun current(): CoroutineDispatcher = if (useLimited()) limited else unbounded

        override fun isDispatchNeeded(context: CoroutineContext): Boolean =
            current().isDispatchNeeded(context)

        override fun dispatch(context: CoroutineContext, block: Runnable) =
            current().dispatch(context, block)
    }

    companion object {
        const val SYNC_IO_PARALLELISM = 3
        const val COMPUTE_PARALLELISM = 2
    }
}
