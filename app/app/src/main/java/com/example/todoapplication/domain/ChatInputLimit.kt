package com.example.todoapplication.domain

/** [TẦNG DOMAIN] Giới hạn độ dài tin nhắn gửi AI Coach. */
object ChatInputLimit {
    /** Khớp `binding:"max=2000"` của ChatInput ở backend. */
    const val MAX_LENGTH = 2000

    /**
     * Cắt còn tối đa [MAX_LENGTH] đơn vị UTF-16 (chặt hơn hoặc bằng cách đếm ký tự của server),
     * không để lại nửa cặp surrogate (emoji) ở cuối.
     */
    fun clamp(text: String): String {
        if (text.length <= MAX_LENGTH) return text
        val end = if (text[MAX_LENGTH - 1].isHighSurrogate()) MAX_LENGTH - 1 else MAX_LENGTH
        return text.substring(0, end)
    }
}
