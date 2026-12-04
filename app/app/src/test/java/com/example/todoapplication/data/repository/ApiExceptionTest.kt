package com.example.todoapplication.data.repository

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class ApiExceptionTest {
    private fun errorResponse(code: Int, body: String): Response<String> =
        Response.error(code, body.toResponseBody("application/json".toMediaType()))

    @Test
    fun `server validation message is available for the user on HTTP 400`() {
        val result = safeApiCall { errorResponse(400, """{"error":"Mật khẩu này quá dễ đoán. Hãy chọn mật khẩu khác"}""") }

        val error = result.exceptionOrNull() as ApiException
        assertEquals(400, error.code)
        assertEquals("Mật khẩu này quá dễ đoán. Hãy chọn mật khẩu khác", error.validationMessage)
    }

    @Test
    fun `technical binding errors are not shown to the user`() {
        val error = ApiException(400, "Dữ liệu không hợp lệ: Key: 'RegisterInput.Email' Error:Field validation for 'Email'")
        assertNull(error.validationMessage)
    }

    @Test
    fun `only HTTP 400 carries a validation message`() {
        assertNull(ApiException(401, "Email hoặc mật khẩu không đúng").validationMessage)
        assertNull(ApiException(500, "Lỗi máy chủ nội bộ").validationMessage)
        assertNull(ApiException(400, "  ").validationMessage)
        assertNull(ApiException(400).validationMessage)
    }

    @Test
    fun `a body that is not JSON leaves the message empty instead of failing`() {
        val result = safeApiCall { errorResponse(502, "<html>Bad Gateway</html>") }

        val error = result.exceptionOrNull() as ApiException
        assertEquals(502, error.code)
        assertNull(error.serverMessage)
    }

    @Test
    fun `successful calls are unaffected`() {
        val result = safeApiCall { Response.success("ok") }
        assertTrue(result.isSuccess)
        assertEquals("ok", result.getOrNull())
    }
}
