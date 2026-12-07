package router

import (
	"context"
	"encoding/json"
	"net"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"
	"todo-backend/internal/infrastructure/qdrant"
)

func TestDeleteAccount_Endpoint(t *testing.T) {
	s := newTestServer(t, Options{})
	session := s.login(t, "a@b.com", "secret123")
	del := func(password string, headers map[string]string) (int, map[string]string) {
		w := s.do(http.MethodDelete, "/api/v1/account", map[string]string{"password": password}, headers)
		body := map[string]string{}
		_ = json.Unmarshal(w.Body.Bytes(), &body)
		return w.Code, body
	}

	if code, _ := del("secret123", nil); code != http.StatusUnauthorized {
		t.Fatalf("without a token: got %d, want 401", code)
	}
	if code, body := del("not-my-password", s.authed()); code != http.StatusBadRequest || body["error"] != "Mật khẩu không đúng" {
		t.Fatalf("wrong password: got %d %v", code, body)
	}
	code, body := del("secret123", s.authed())
	if code != http.StatusOK {
		t.Fatalf("delete: got %d %v", code, body)
	}
	if at, err := time.Parse(time.RFC3339, body["purge_after"]); err != nil || time.Until(at) < 29*24*time.Hour {
		t.Fatalf("purge_after = %q (%v)", body["purge_after"], err)
	}
	if w := s.do(http.MethodPost, "/api/v1/auth/refresh", map[string]string{"refresh_token": session.RefreshToken}, nil); w.Code != http.StatusUnauthorized {
		t.Fatalf("refresh after deletion: got %d, want 401", w.Code)
	}
}

func TestQdrantDeleteAllByUser_RemovesOnlyThatUsersMemories(t *testing.T) {
	fake := &fakeQdrant{owners: map[string]string{ownMemoryID: "user-1", otherMemoryID: "user-2"}}
	srv := httptest.NewServer(fake.handler(t))
	t.Cleanup(srv.Close)
	host, port, err := net.SplitHostPort(srv.Listener.Addr().String())
	if err != nil {
		t.Fatal(err)
	}
	client := qdrant.NewQdrantClient(host, port)

	if err := client.DeleteAllByUser(context.Background(), "user-1"); err != nil {
		t.Fatalf("delete all: %v", err)
	}
	if fake.has(ownMemoryID) || !fake.has(otherMemoryID) {
		t.Fatal("must delete only the memories of that user")
	}
	if err := client.DeleteAllByUser(context.Background(), ""); err == nil {
		t.Fatal("an empty user id must be refused")
	}
}
