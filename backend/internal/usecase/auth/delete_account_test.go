package auth

import (
	"context"
	"errors"
	"testing"
	"time"
	"todo-backend/internal/domain"
)

func TestDeleteAccount_BlocksEverySessionAndLogin(t *testing.T) {
	uc, repo, session := setup(t)
	ctx := context.Background()
	id := userOf(t, repo).ID

	purgeAfter, err := uc.DeleteAccount(ctx, id, "secret123")
	if err != nil {
		t.Fatalf("delete account: %v", err)
	}
	if d := time.Until(purgeAfter); d < 30*24*time.Hour-time.Minute || d > 30*24*time.Hour {
		t.Fatalf("data should be purged in about 30 days, got %v", d)
	}
	if userOf(t, repo).DeletedAt == nil {
		t.Fatal("account must be marked deleted, not removed immediately")
	}
	if _, err := uc.Login(ctx, LoginInput{Email: "a@b.com", Password: "secret123"}); !errors.Is(err, domain.ErrInvalidCredentials) {
		t.Fatalf("login after deletion: got %v, want ErrInvalidCredentials", err)
	}
	if _, err := uc.Refresh(ctx, session.RefreshToken); !errors.Is(err, domain.ErrInvalidToken) {
		t.Fatalf("refresh after deletion: got %v, want ErrInvalidToken", err)
	}
	// Email chưa dùng lại được trong thời gian chờ
	if _, err := uc.Register(ctx, RegisterInput{Email: "a@b.com", Password: "k7#Vq2mZ", Name: "B"}); !errors.Is(err, domain.ErrEmailExists) {
		t.Fatalf("register with the same email: got %v, want ErrEmailExists", err)
	}
	// Access token còn hạn không đổi được gì nữa ở nhóm thao tác tài khoản
	if _, err := uc.ChangePassword(ctx, id, "secret123", "n3w-Passw0rd!"); !errors.Is(err, domain.ErrInvalidToken) {
		t.Fatalf("change password after deletion: got %v, want ErrInvalidToken", err)
	}
	if _, err := uc.DeleteAccount(ctx, id, "secret123"); !errors.Is(err, domain.ErrInvalidToken) {
		t.Fatalf("deleting twice: got %v, want ErrInvalidToken", err)
	}
}

func TestDeleteAccount_NeedsTheCorrectPassword(t *testing.T) {
	uc, repo, session := setup(t)
	ctx := context.Background()
	id := userOf(t, repo).ID

	_, err := uc.DeleteAccount(ctx, id, "not-my-password")
	var ve *domain.ValidationError
	if !errors.As(err, &ve) || ve.Message != "Mật khẩu không đúng" {
		t.Fatalf("wrong password: got %v", err)
	}
	if userOf(t, repo).DeletedAt != nil {
		t.Fatal("account must not be deleted")
	}
	if _, err := uc.Refresh(ctx, session.RefreshToken); err != nil {
		t.Fatalf("a rejected request must not sign the user out: %v", err)
	}

	// Kẻ cầm access token không thử mật khẩu vô hạn được
	for i := 0; i < 4; i++ {
		_, _ = uc.DeleteAccount(ctx, id, "guess")
	}
	if _, err := uc.DeleteAccount(ctx, id, "secret123"); err == nil {
		t.Fatal("after 5 wrong passwords the account is locked, deletion must be refused")
	}
}
