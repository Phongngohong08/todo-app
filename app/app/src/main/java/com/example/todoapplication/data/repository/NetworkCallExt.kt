package com.example.todoapplication.data.repository

/**
 * Lỗi HTTP kèm mã trạng thái, để tầng trên phân biệt (vd 429 = rate limit) và hiển thị thông báo phù hợp.
 * [serverMessage] là trường "error" trong body lỗi của server (nếu có).
 */
class ApiException(val code: Int, val serverMessage: String? = null) : Exception("HTTP $code") {
    /** true nếu server báo quá tải / hết hạn mức AI (HTTP 429). */
    val isRateLimited: Boolean get() = code == 429

    /**
     * Thông báo kiểm tra dữ liệu do server soạn bằng tiếng Việt (vd "Mật khẩu này quá dễ đoán..."), dùng được để hiện
     * cho người dùng. Lỗi định dạng JSON/thẻ binding bắt đầu bằng "Dữ liệu không hợp lệ" chứa chi tiết kỹ thuật nên bị loại.
     */
    val validationMessage: String?
        get() = serverMessage?.takeIf { code == 400 && it.isNotBlank() && !it.startsWith("Dữ liệu không hợp lệ") }
}

/**
 * Đọc trường "error" trong body lỗi dạng {"error": "..."}; null nếu không có hoặc không phải JSON.
 * Dùng JsonParser (cây JSON) thay vì ánh xạ vào class: không dính tới R8 đổi tên trường.
 */
@Suppress("DEPRECATION") // JsonParser.parseString chỉ có từ Gson 2.8.6; bản Retrofit đang dùng kéo theo Gson cũ hơn
internal fun errorMessageOf(response: retrofit2.Response<*>): String? = try {
    val text = response.errorBody()?.string()
    if (text.isNullOrBlank()) null
    else com.google.gson.JsonParser().parse(text).asJsonObject.get("error")?.asString
} catch (e: Exception) {
    null
}

/**
 * Thông báo cho lỗi khi gọi tính năng AI. Backend trả 429 khi người dùng gửi quá nhanh / hết lượt AI
 * trong ngày / Gemini hết quota, và 503 khi server chưa cấu hình AI; các lỗi khác dùng [fallback].
 */
fun Throwable.aiFailureMessage(fallback: String): String = when {
    this is ApiException && isRateLimited ->
        "Bạn đã dùng hết lượt AI hoặc thao tác quá nhanh. Vui lòng thử lại sau."
    this is ApiException && code == 503 -> "Tính năng AI tạm thời chưa khả dụng."
    else -> fallback
}

/** Bọc một lời gọi Retrofit thành [Result], dùng chung cho mọi repository. */
internal inline fun <T> safeApiCall(block: () -> retrofit2.Response<T>): Result<T> = try {
    val resp = block()
    val body = resp.body()
    if (resp.isSuccessful && body != null) Result.success(body)
    else Result.failure(ApiException(resp.code(), if (resp.isSuccessful) null else errorMessageOf(resp)))
} catch (e: Exception) {
    Result.failure(e)
}
