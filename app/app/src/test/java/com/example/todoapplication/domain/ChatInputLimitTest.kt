package com.example.todoapplication.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatInputLimitTest {

    @Test
    fun `text up to the limit is unchanged`() {
        val text = "ệ".repeat(2000)
        assertEquals(text, ChatInputLimit.clamp(text))
    }

    @Test
    fun `longer text is cut to 2000 characters`() {
        assertEquals("a".repeat(2000), ChatInputLimit.clamp("a".repeat(2500)))
    }

    @Test
    fun `emoji at the boundary is not split in half`() {
        // Emoji chiếm 2 ký tự UTF-16: nằm vắt qua mốc 2000 thì bỏ cả cặp
        val text = "a".repeat(1999) + "😀" + "b"
        assertEquals("a".repeat(1999), ChatInputLimit.clamp(text))
    }
}
