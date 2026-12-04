package com.example.todoapplication.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PasswordPolicyTest {
    @Test
    fun rejectsPasswordsShorterThanEightCharacters() {
        assertNotNull(PasswordPolicy.check(""))
        assertNotNull(PasswordPolicy.check("1234567"))
        assertNull(PasswordPolicy.check("12345678"))
    }

    @Test
    fun countsCharactersNotBytes() {
        // 7 ký tự nhưng 10 byte: vẫn thiếu
        assertNotNull(PasswordPolicy.check("mậtkhẩu"))
        assertNull(PasswordPolicy.check("mậtkhẩu1"))
    }

    @Test
    fun countsEmojiAsOneCharacter() {
        // Mỗi emoji là 2 đơn vị UTF-16 nhưng chỉ là 1 ký tự: 4 emoji không đủ 8 ký tự
        assertNotNull(PasswordPolicy.check("😀😀😀😀"))
        assertNull(PasswordPolicy.check("😀😀😀😀😀😀😀😀"))
    }

    @Test
    fun rejectsPasswordsOverBcryptLimit() {
        assertNull(PasswordPolicy.check("a".repeat(72)))
        assertEquals("Mật khẩu quá dài (tối đa 72 byte)", PasswordPolicy.check("a".repeat(73)))
    }
}
