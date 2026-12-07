package com.example.todoapplication.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RootWarningPolicyTest {
    @Test
    fun `warns on a rooted device until acknowledged`() {
        assertTrue(RootWarningPolicy.shouldWarn(acknowledged = false) { true })
        assertFalse(RootWarningPolicy.shouldWarn(acknowledged = true) { true })
    }

    @Test
    fun `stays quiet on a normal device`() {
        assertFalse(RootWarningPolicy.shouldWarn(acknowledged = false) { false })
    }

    @Test
    fun `a failing check never blocks or nags the user`() {
        assertFalse(RootWarningPolicy.shouldWarn(acknowledged = false) { error("không đọc được hệ thống") })
    }
}
