package router

import (
	"net/http"
	"testing"
)

func TestSecurityHeaders_SentOnEveryResponse(t *testing.T) {
	s := newTestServer(t, Options{CORSAllowedOrigins: []string{"https://app.example"}})
	want := map[string]string{
		"X-Content-Type-Options":    "nosniff",
		"X-Frame-Options":           "DENY",
		"Strict-Transport-Security": "max-age=31536000; includeSubDomains",
		"Referrer-Policy":           "no-referrer",
		"Permissions-Policy":        "geolocation=(), microphone=(), camera=()",
	}

	cases := []struct {
		name         string
		method, path string
		headers      map[string]string
		status       int
	}{
		{"health", http.MethodGet, "/healthz", nil, http.StatusOK},
		{"unauthorized", http.MethodGet, "/api/v1/tasks", nil, http.StatusUnauthorized},
		{"unknown route", http.MethodGet, "/nope", nil, http.StatusNotFound},
		// CORS preflight kết thúc sớm trong CORSMiddleware — header vẫn phải có
		{"cors preflight", http.MethodOptions, "/api/v1/tasks",
			map[string]string{"Origin": "https://app.example"}, http.StatusNoContent},
	}
	for _, tc := range cases {
		w := s.do(tc.method, tc.path, nil, tc.headers)
		if w.Code != tc.status {
			t.Errorf("%s: got status %d, want %d", tc.name, w.Code, tc.status)
		}
		for name, value := range want {
			if got := w.Header().Get(name); got != value {
				t.Errorf("%s: header %s = %q, want %q", tc.name, name, got, value)
			}
		}
	}
}
