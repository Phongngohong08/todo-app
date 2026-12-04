package router

import (
	"bufio"
	"bytes"
	"encoding/json"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"todo-backend/internal/usecase/auth"

	"github.com/gin-gonic/gin"
)

func captureLogs(t *testing.T) *bytes.Buffer {
	t.Helper()
	var buf bytes.Buffer
	previous := slog.Default()
	slog.SetDefault(slog.New(slog.NewJSONHandler(&buf, nil)))
	t.Cleanup(func() { slog.SetDefault(previous) })
	return &buf
}

func (s *testServer) login(t *testing.T, email, password string) auth.AuthResponse {
	t.Helper()
	w := s.do(http.MethodPost, "/api/v1/auth/login", map[string]string{"email": email, "password": password}, nil)
	if w.Code != http.StatusOK {
		t.Fatalf("login: got %d (%s)", w.Code, w.Body.String())
	}
	var res auth.AuthResponse
	if err := json.Unmarshal(w.Body.Bytes(), &res); err != nil {
		t.Fatal(err)
	}
	return res
}

func (s *testServer) changePassword(current, next string) *httptest.ResponseRecorder {
	return s.do(http.MethodPut, "/api/v1/account/password",
		map[string]string{"current_password": current, "new_password": next}, s.authed())
}

func TestChangePassword_RequiresLogin(t *testing.T) {
	s := newTestServer(t, Options{})
	w := s.do(http.MethodPut, "/api/v1/account/password",
		map[string]string{"current_password": "secret123", "new_password": "n3w-Passw0rd!"}, nil)
	if w.Code != http.StatusUnauthorized {
		t.Fatalf("got %d, want 401", w.Code)
	}
}

func TestChangePassword_Endpoint(t *testing.T) {
	s := newTestServer(t, Options{})
	otherDevice := s.login(t, "a@b.com", "secret123")

	// Sai mật khẩu hiện tại / mật khẩu mới yếu: 400 (không phải 401, để app không hiểu nhầm là hết phiên)
	w := s.changePassword("not-my-password", "n3w-Passw0rd!")
	if w.Code != http.StatusBadRequest || !strings.Contains(w.Body.String(), "Mật khẩu hiện tại không đúng") {
		t.Fatalf("wrong current password: got %d %s", w.Code, w.Body.String())
	}
	if w := s.changePassword("secret123", "12345678"); w.Code != http.StatusBadRequest {
		t.Fatalf("weak new password: got %d, want 400", w.Code)
	}

	w = s.changePassword("secret123", "n3w-Passw0rd!")
	if w.Code != http.StatusOK {
		t.Fatalf("change password: got %d (%s)", w.Code, w.Body.String())
	}
	var res auth.AuthResponse
	if err := json.Unmarshal(w.Body.Bytes(), &res); err != nil {
		t.Fatal(err)
	}
	if res.Token == "" || res.RefreshToken == "" {
		t.Fatalf("response must carry a new token pair, got %+v", res)
	}
	if strings.Contains(w.Body.String(), "password_hash") {
		t.Fatal("response must not include the password hash")
	}

	// Thiết bị khác bị từ chối ở lần refresh kế tiếp; thiết bị vừa đổi vẫn refresh được
	if w := s.do(http.MethodPost, "/api/v1/auth/refresh", map[string]string{"refresh_token": otherDevice.RefreshToken}, nil); w.Code != http.StatusUnauthorized {
		t.Fatalf("other device refresh: got %d, want 401", w.Code)
	}
	if w := s.do(http.MethodPost, "/api/v1/auth/refresh", map[string]string{"refresh_token": res.RefreshToken}, nil); w.Code != http.StatusOK {
		t.Fatalf("this device refresh: got %d, want 200", w.Code)
	}
}

func TestChangePassword_RateLimitedPerUser(t *testing.T) {
	s := newTestServer(t, Options{})
	for i := 0; i < 5; i++ {
		if w := s.changePassword("not-my-password", "n3w-Passw0rd!"); w.Code != http.StatusBadRequest {
			t.Fatalf("attempt %d: got %d, want 400", i+1, w.Code)
		}
	}
	w := s.changePassword("not-my-password", "n3w-Passw0rd!")
	if w.Code != http.StatusTooManyRequests || w.Header().Get("Retry-After") == "" {
		t.Fatalf("6th attempt: got %d, want 429 with Retry-After", w.Code)
	}
}

// ── Log (mục 3) ──────────────────────────────────────────────────────────────

func TestLogs_AreJSONAndHoldNoSecrets(t *testing.T) {
	s := newTestServer(t, Options{})
	logs := captureLogs(t)

	const email, wrongPassword = "victim@example.com", "SuperSecret-Pw1"
	s.do(http.MethodPost, "/api/v1/auth/login", map[string]string{"email": email, "password": wrongPassword}, nil)
	res := s.login(t, "a@b.com", "secret123")
	s.changePassword("secret123", "n3w-Passw0rd!")
	// Từ khóa tìm kiếm nằm trong query string; request này bị từ chối ở bước xác thực
	s.do(http.MethodGet, "/api/v1/tasks?q=my-private-search", nil, nil)

	out := logs.String()
	for _, secret := range []string{email, wrongPassword, "secret123", "n3w-Passw0rd!", res.Token, res.RefreshToken, "my-private-search"} {
		if strings.Contains(out, secret) {
			t.Errorf("log must not contain %q", secret)
		}
	}

	events := map[string]map[string]any{}
	sc := bufio.NewScanner(logs)
	for sc.Scan() {
		var line map[string]any
		if err := json.Unmarshal(sc.Bytes(), &line); err != nil {
			t.Fatalf("every log line must be JSON, got %q: %v", sc.Text(), err)
		}
		if msg, _ := line["msg"].(string); msg != "" {
			events[msg] = line
		}
	}

	failed := events["auth.login.failed"]
	if failed == nil || failed["email_hash"] != hashEmail(email) || failed["ip"] == nil {
		t.Errorf("failed login should log a hash of the email and the IP, got %v", failed)
	}
	if ok := events["auth.login.success"]; ok == nil || ok["user_id"] == nil {
		t.Errorf("successful login should log the user id, got %v", ok)
	}
	if ev := events["auth.password.changed"]; ev == nil || ev["user_id"] == nil {
		t.Errorf("password change should be logged, got %v", ev)
	}
	req := events["http.request"]
	if req == nil || req["route"] != "/api/v1/tasks" || req["status"] != float64(http.StatusUnauthorized) {
		t.Errorf("request log should hold the route pattern and status without the query string, got %v", req)
	}
}

func TestRequestLog_SkipsHealthCheck(t *testing.T) {
	s := newTestServer(t, Options{})
	logs := captureLogs(t)
	s.do(http.MethodGet, "/healthz", nil, nil)
	if logs.Len() != 0 {
		t.Fatalf("health checks run every few seconds and must not be logged, got %s", logs.String())
	}
}

func TestRecovery_LogsJSONAndHidesDetails(t *testing.T) {
	gin.SetMode(gin.TestMode)
	engine := gin.New()
	engine.Use(RecoveryMiddleware())
	engine.GET("/boom", func(c *gin.Context) { panic("internal detail 12345") })
	logs := captureLogs(t)

	w := httptest.NewRecorder()
	engine.ServeHTTP(w, httptest.NewRequest(http.MethodGet, "/boom", nil))

	if w.Code != http.StatusInternalServerError || strings.Contains(w.Body.String(), "12345") {
		t.Fatalf("got %d %s: want 500 without internal details", w.Code, w.Body.String())
	}
	var line map[string]any
	if err := json.Unmarshal(bytes.TrimSpace(logs.Bytes()), &line); err != nil || line["msg"] != "http.panic" {
		t.Fatalf("panic should be logged as one JSON line, got %q (%v)", logs.String(), err)
	}
}
