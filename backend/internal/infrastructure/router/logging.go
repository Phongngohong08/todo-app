package router

import (
	"crypto/sha256"
	"encoding/hex"
	"fmt"
	"log/slog"
	"net/http"
	"runtime/debug"
	"strings"
	"time"

	"github.com/gin-gonic/gin"
)

// RequestLogMiddleware ghi một dòng log JSON cho mỗi request (thay cho bộ ghi log mặc định của gin).
// Không ghi query string, body, header hay đường dẫn thật: chỉ ghi mẫu đường dẫn (/api/v1/tasks/:id),
// nên không lẫn từ khóa tìm kiếm hay ID của người dùng vào log.
func RequestLogMiddleware() gin.HandlerFunc {
	return func(c *gin.Context) {
		start := time.Now()
		c.Next()

		if c.Request.URL.Path == "/healthz" { // Docker gọi vài giây một lần
			return
		}
		route := c.FullPath()
		if route == "" {
			route = "(unmatched)"
		}
		status := c.Writer.Status()
		level := slog.LevelInfo
		switch {
		case status >= http.StatusInternalServerError:
			level = slog.LevelError
		case status >= http.StatusBadRequest:
			level = slog.LevelWarn
		}
		attrs := []slog.Attr{
			slog.String("method", c.Request.Method),
			slog.String("route", route),
			slog.Int("status", status),
			slog.Int64("latency_ms", time.Since(start).Milliseconds()),
			slog.String("ip", c.ClientIP()),
		}
		if userID := c.GetString("userID"); userID != "" {
			attrs = append(attrs, slog.String("user_id", userID))
		}
		slog.LogAttrs(c.Request.Context(), level, "http.request", attrs...)
	}
}

// RecoveryMiddleware bắt panic, ghi một dòng log JSON kèm stack và trả 500 với thông báo chung.
// (Bộ phục hồi mặc định của gin in chữ thường ra stderr.)
func RecoveryMiddleware() gin.HandlerFunc {
	return gin.CustomRecoveryWithWriter(nil, func(c *gin.Context, err any) {
		slog.Error("http.panic", "route", c.FullPath(), "error", fmt.Sprint(err), "stack", string(debug.Stack()))
		c.AbortWithStatusJSON(http.StatusInternalServerError, gin.H{"error": internalErrorMessage})
	})
}

// hashEmail trả về dấu vết ngắn của email để đối chiếu các lần đăng nhập sai vào cùng một tài khoản mà không ghi
// email thô vào log (SHA-256 của email đã chuẩn hóa, lấy 8 byte đầu). Dùng để tương quan, không phải để ẩn danh hoàn toàn.
func hashEmail(email string) string {
	sum := sha256.Sum256([]byte(strings.ToLower(strings.TrimSpace(email))))
	return hex.EncodeToString(sum[:8])
}
