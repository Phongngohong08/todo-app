package com.example.todoapplication.ui.viewmodel

import com.example.todoapplication.data.model.AuthResponse
import com.example.todoapplication.data.model.DeleteAccountResponse
import com.example.todoapplication.data.model.User
import com.example.todoapplication.data.repository.ApiException
import com.example.todoapplication.data.repository.AuthRepository
import com.example.todoapplication.data.repository.CategoryRepository
import com.example.todoapplication.data.repository.LocalPrefs
import com.example.todoapplication.data.repository.PreferencesRepository
import com.example.todoapplication.data.repository.TaskRepository
import com.example.todoapplication.data.sync.SyncController
import com.example.todoapplication.data.sync.SyncResult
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
import org.mockito.kotlin.any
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
        whenever(prefs.dailyGoal).thenReturn(MutableStateFlow(3))
        whenever(prefs.daysOff).thenReturn(MutableStateFlow("SAT,SUN"))
        whenever(prefs.digestEnabled).thenReturn(MutableStateFlow(true))
        whenever(prefs.digestTime).thenReturn(MutableStateFlow("07:30"))
        whenever(prefs.weeklyReviewEnabled).thenReturn(MutableStateFlow(true))
        whenever(prefs.allDayReminderTime).thenReturn(MutableStateFlow("08:00"))
        whenever(prefs.appLockEnabled).thenReturn(MutableStateFlow(false))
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

    // ── Đổi mật khẩu ──

    private fun SettingsViewModel.changePasswordResult(current: String, new: String): String? {
        var result: String? = "chưa gọi onDone"
        changePassword(current, new) { result = it }
        return result
    }

    @Test
    fun `change password refuses a new password that is too short without calling the server`() = runTest(dispatcher) {
        val message = viewModel().changePasswordResult("old-password", "short")

        assertEquals("Mật khẩu phải có ít nhất 8 ký tự", message)
        verifyBlocking(auth, never()) { changePassword(any(), any()) }
    }

    @Test
    fun `change password refuses reusing the current password without calling the server`() = runTest(dispatcher) {
        val message = viewModel().changePasswordResult("same-password", "same-password")

        assertEquals("Mật khẩu mới phải khác mật khẩu hiện tại", message)
        verifyBlocking(auth, never()) { changePassword(any(), any()) }
    }

    @Test
    fun `change password succeeds and reports no error`() = runTest(dispatcher) {
        whenever(auth.changePassword("old-password", "n3w-Passw0rd!")).thenReturn(Result.success(authResponse))
        var result: String? = "chưa gọi onDone"

        viewModel().changePassword("old-password", "n3w-Passw0rd!") { result = it }
        advanceUntilIdle()

        assertEquals(null, result)
    }

    @Test
    fun `change password shows the message the server wrote for a rejected password`() = runTest(dispatcher) {
        whenever(auth.changePassword("old-password", "12345678"))
            .thenReturn(Result.failure(ApiException(400, "Mật khẩu này quá dễ đoán. Hãy chọn mật khẩu khác")))
        var result: String? = null

        viewModel().changePassword("old-password", "12345678") { result = it }
        advanceUntilIdle()

        assertEquals("Mật khẩu này quá dễ đoán. Hãy chọn mật khẩu khác", result)
    }

    @Test
    fun `change password explains rate limiting and network failures`() = runTest(dispatcher) {
        whenever(auth.changePassword("old-password", "n3w-Passw0rd!"))
            .thenReturn(Result.failure(ApiException(429, "Bạn thao tác quá nhanh")))
            .thenReturn(Result.failure(java.io.IOException("offline")))
        val vm = viewModel()
        val results = mutableListOf<String?>()

        repeat(2) { vm.changePassword("old-password", "n3w-Passw0rd!") { results += it } }
        advanceUntilIdle()

        assertEquals(
            listOf(
                "Bạn thử quá nhiều lần. Vui lòng thử lại sau ít phút.",
                "Không kết nối được máy chủ. Kiểm tra mạng rồi thử lại."
            ),
            results
        )
    }

    // ── Xóa tài khoản ──

    @Test
    fun `deleting the account sends the user back to login`() = runTest(dispatcher) {
        whenever(auth.deleteAccount("my-password"))
            .thenReturn(Result.success(DeleteAccountResponse("2027-01-06T00:00:00Z")))
        val vm = viewModel()
        val events = mutableListOf<SettingsEvent>()
        backgroundScope.launch { vm.events.collect { events += it } }
        var result: String? = "chưa gọi onDone"

        vm.deleteAccount("my-password") { result = it }
        advanceUntilIdle()

        assertEquals(null, result)
        assertEquals(SettingsEvent.LoggedOut, events.single())
    }

    @Test
    fun `a rejected deletion keeps the user signed in and shows the server message`() = runTest(dispatcher) {
        whenever(auth.deleteAccount("wrong")).thenReturn(Result.failure(ApiException(400, "Mật khẩu không đúng")))
        val vm = viewModel()
        val events = mutableListOf<SettingsEvent>()
        backgroundScope.launch { vm.events.collect { events += it } }
        var result: String? = null

        vm.deleteAccount("wrong") { result = it }
        advanceUntilIdle()

        assertEquals("Mật khẩu không đúng", result)
        assertEquals(emptyList<SettingsEvent>(), events)
    }

    private val authResponse = AuthResponse(
        token = "access", refreshToken = "refresh", expiresIn = 900,
        user = User(id = "u1", email = "a@b.com", name = "A", createdAt = "", updatedAt = "")
    )
}
