package com.example.todoapplication.ui.viewmodel

import com.example.todoapplication.data.repository.AuthRepository
import com.example.todoapplication.data.repository.CategoryRepository
import com.example.todoapplication.data.repository.LocalPrefs
import com.example.todoapplication.data.repository.PreferencesRepository
import com.example.todoapplication.data.repository.TaskRepository
import com.example.todoapplication.data.sync.SyncController
import com.example.todoapplication.data.sync.SyncMetrics
import com.example.todoapplication.data.sync.SyncResult
import com.example.todoapplication.di.ExperimentConfig
import com.example.todoapplication.di.SchedulingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyBlocking
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var taskRepository: TaskRepository
    private lateinit var sync: SyncController
    private lateinit var auth: AuthRepository
    private lateinit var prefs: LocalPrefs

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        taskRepository = mock()
        sync = mock()
        auth = mock()
        prefs = mock()
        whenever(taskRepository.observePendingSyncCount()).thenReturn(flowOf(0))
        whenever(sync.isSyncing).thenReturn(flowOf(false))
        whenever(sync.lastMetrics).thenReturn(flowOf(null))
        whenever(prefs.dailyGoal).thenReturn(MutableStateFlow(3))
        whenever(prefs.daysOff).thenReturn(MutableStateFlow("SAT,SUN"))
        whenever(prefs.digestEnabled).thenReturn(MutableStateFlow(true))
        whenever(prefs.digestTime).thenReturn(MutableStateFlow("07:30"))
        whenever(prefs.weeklyReviewEnabled).thenReturn(MutableStateFlow(true))
        whenever(prefs.allDayReminderTime).thenReturn(MutableStateFlow("08:00"))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(): SettingsViewModel {
        val categories: CategoryRepository = mock()
        whenever(categories.observeAll()).thenReturn(flowOf(CategoryRepository.DEFAULTS))
        return SettingsViewModel(mock<PreferencesRepository>(), categories, prefs, taskRepository, sync, auth, rescheduleNotifications = {})
    }

    @Test
    fun `days off are read from local prefs`() {
        assertEquals(setOf("SAT", "SUN"), viewModel().uiState.value.daysOff)
    }

    @Test
    fun `logout from this device goes straight through when nothing is waiting to sync`() = runTest(dispatcher) {
        whenever(taskRepository.pendingSyncCount()).thenReturn(0)
        val vm = viewModel()
        val events = mutableListOf<SettingsEvent>()
        backgroundScope.launch { vm.events.collect { events += it } }

        vm.requestLogout()
        advanceUntilIdle()

        verify(auth).logout(false)
        assertEquals(SettingsEvent.LoggedOut, events.single())
    }

    @Test
    fun `logout asks for confirmation when unsynced changes cannot be pushed`() = runTest(dispatcher) {
        whenever(taskRepository.pendingSyncCount()).thenReturn(3)
        whenever(sync.syncNow()).thenReturn(SyncResult.NetworkError)
        val vm = viewModel()
        val events = mutableListOf<SettingsEvent>()
        backgroundScope.launch { vm.events.collect { events += it } }

        vm.requestLogout(allDevices = true)
        advanceUntilIdle()

        verifyBlocking(sync) { syncNow() }
        verify(auth, never()).logout(true)
        assertEquals(SettingsEvent.ConfirmLogout(3, allDevices = true), events.single())
    }

    @Test
    fun `seedBenchmarkTasks inserts sample tasks and updates status`() = runTest(dispatcher) {
        whenever(taskRepository.seedBenchmarkTasks(50)).thenReturn(50)
        whenever(taskRepository.pendingSyncCount()).thenReturn(50)
        val vm = viewModel()
        val events = mutableListOf<SettingsEvent>()
        backgroundScope.launch { vm.events.collect { events += it } }

        vm.seedBenchmarkTasks(50)
        advanceUntilIdle()

        verifyBlocking(taskRepository) { seedBenchmarkTasks(50) }
        assertEquals(
            SettingsEvent.Message("Đã tạo 50 task mẫu (chờ đồng bộ: 50)"),
            events.single()
        )
        assertEquals("Đã tạo 50 task mẫu (chờ đồng bộ: 50)", vm.uiState.value.benchmarkStatus)
    }

    @Test
    fun `triggerBenchmarkSync calls syncNow and reports elapsed time`() = runTest(dispatcher) {
        val metricsFlow = MutableStateFlow<SyncMetrics?>(null)
        whenever(sync.lastMetrics).thenReturn(metricsFlow)
        whenever(taskRepository.pendingSyncCount()).thenReturn(50, 0)
        whenever(sync.syncNow()).thenAnswer {
            metricsFlow.value = SyncMetrics(
                mode = ExperimentConfig.mode.value,
                result = SyncResult.Success,
                pushDurationMs = 320L,
                totalDurationMs = 390L,
                pushedTasks = 50,
                beforePending = 50
            )
            SyncResult.Success
        }
        ExperimentConfig.setMode(SchedulingMode.PROPOSED, persist = false)
        val vm = viewModel()

        vm.triggerBenchmarkSync()
        advanceUntilIdle()

        verifyBlocking(sync) { syncNow() }
        val status = vm.uiState.value.benchmarkStatus.orEmpty()
        assert(status.contains("PROPOSED") && status.contains("Push: 320 ms") && status.contains("Tổng: 390 ms") && status.contains("50/50")) {
            "Unexpected benchmark status: $status"
        }
        assertEquals(320L, vm.uiState.value.proposedPushMs)
    }

    @Test
    fun `lastMetrics updates baseline and proposed push times side by side`() = runTest(dispatcher) {
        val metricsFlow = MutableStateFlow<SyncMetrics?>(null)
        whenever(sync.lastMetrics).thenReturn(metricsFlow)
        val vm = viewModel()

        metricsFlow.value = SyncMetrics(SchedulingMode.BASELINE, SyncResult.Success, 1200L, 1380L, 50, 50)
        advanceUntilIdle()
        metricsFlow.value = SyncMetrics(SchedulingMode.PROPOSED, SyncResult.Success, 340L, 410L, 50, 50)
        advanceUntilIdle()

        assertEquals(1200L, vm.uiState.value.baselinePushMs)
        assertEquals(340L, vm.uiState.value.proposedPushMs)
    }

    @Test
    fun `clearReminders invokes clearReminderQueue and notifies user`() = runTest(dispatcher) {
        var cleared = false
        val categories: CategoryRepository = mock()
        whenever(categories.observeAll()).thenReturn(flowOf(CategoryRepository.DEFAULTS))
        val vm = SettingsViewModel(
            mock<PreferencesRepository>(),
            categories,
            prefs,
            taskRepository,
            sync,
            auth,
            rescheduleNotifications = {},
            clearReminderQueue = { cleared = true }
        )
        val events = mutableListOf<SettingsEvent>()
        backgroundScope.launch { vm.events.collect { events += it } }

        vm.clearReminders()
        advanceUntilIdle()

        assert(cleared)
        assertEquals(
            SettingsEvent.Message("Đã dọn lịch ReminderWorker khỏi WorkManager"),
            events.single()
        )
    }
}
