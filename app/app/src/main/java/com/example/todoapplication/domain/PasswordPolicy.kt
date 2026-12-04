package com.example.todoapplication.domain

/**
 * Quy tắc mật khẩu, khớp với backend (usecase/auth/password.go): tối thiểu 8 ký tự, tối đa 72 byte (giới hạn của bcrypt).
 * Danh sách mật khẩu phổ biến chỉ kiểm tra ở server; app hiện thông báo server trả về (xem ApiException.validationMessage).
 * Không áp khi đăng nhập, để tài khoản cũ có mật khẩu ngắn vẫn vào được.
 */
object PasswordPolicy {
    const val MIN_LENGTH = 8
    const val MAX_BYTES = 72

    /** Trả về thông báo lỗi tiếng Việt, hoặc null nếu mật khẩu qua được phần kiểm tra trên máy. */
    fun check(password: String): String? = when {
        password.codePointCount(0, password.length) < MIN_LENGTH -> "Mật khẩu phải có ít nhất $MIN_LENGTH ký tự"
        password.toByteArray(Charsets.UTF_8).size > MAX_BYTES -> "Mật khẩu quá dài (tối đa $MAX_BYTES byte)"
        else -> null
    }
}
