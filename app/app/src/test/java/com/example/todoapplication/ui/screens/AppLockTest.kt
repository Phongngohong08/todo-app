package com.example.todoapplication.ui.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AppLockTest {
    @Before
    fun freshProcess() = AppLock.reset()

    private val locked get() = AppLock.locked.value

    @Test
    fun `locks on the first start of the process when enabled`() {
        AppLock.onStart(enabled = true, now = 0)
        assertTrue(locked)
    }

    @Test
    fun `never locks when disabled or signed out`() {
        AppLock.onStart(enabled = false, now = 0)
        assertFalse(locked)
    }

    @Test
    fun `a short trip to another app does not lock again`() {
        AppLock.onStart(enabled = true, now = 0)
        AppLock.unlock()
        AppLock.onStop(now = 1_000)
        AppLock.onStart(enabled = true, now = 1_000 + AppLock.RELOCK_AFTER_MS)
        assertFalse(locked)
    }

    @Test
    fun `locks again after being in the background too long`() {
        AppLock.onStart(enabled = true, now = 0)
        AppLock.unlock()
        AppLock.onStop(now = 1_000)
        AppLock.onStart(enabled = true, now = 1_001 + AppLock.RELOCK_AFTER_MS)
        assertTrue(locked)
    }

    // Thoát ra rồi vào lại thật nhanh không được dùng để né màn khóa
    @Test
    fun `stays locked if the user left without authenticating`() {
        AppLock.onStart(enabled = true, now = 0)
        AppLock.onStop(now = 100)
        AppLock.onStart(enabled = true, now = 200)
        assertTrue(locked)
    }

    @Test
    fun `turning the lock on while using the app does not lock immediately`() {
        AppLock.onStart(enabled = false, now = 0)
        AppLock.onStop(now = 100)
        AppLock.onStart(enabled = true, now = 200)
        assertFalse(locked)
    }

    @Test
    fun `outside views hide content only while the lock applies`() {
        assertTrue(AppLock.hidesContent(enabled = true, loggedIn = true))
        assertFalse(AppLock.hidesContent(enabled = false, loggedIn = true))
        assertFalse(AppLock.hidesContent(enabled = true, loggedIn = false))
    }
}
