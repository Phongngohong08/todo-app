package auth

import (
	"context"
	"errors"
	"testing"
	"time"
	"todo-backend/internal/domain"
)

func userOf(t *testing.T, repo *mockUserRepo) *domain.User {
	t.Helper()
	for _, u := range repo.byID {
		return u
	}
	t.Fatal("no user")
	return nil
}

func wrongLogins(t *testing.T, uc *AuthUseCase, n int) {
	t.Helper()
	for i := 0; i < n; i++ {
		_, err := uc.Login(context.Background(), LoginInput{Email: "a@b.com", Password: "wrong-password"})
		if !errors.Is(err, domain.ErrInvalidCredentials) {
			t.Fatalf("wrong login %d: got %v, want ErrInvalidCredentials", i+1, err)
		}
	}
}

func TestLogin_LocksAccountAfterFiveWrongPasswords(t *testing.T) {
	uc, repo, _ := setup(t)
	wrongLogins(t, uc, 4)
	if _, err := uc.Login(context.Background(), LoginInput{Email: "a@b.com", Password: "secret123"}); err != nil {
		t.Fatalf("4 wrong attempts must not lock the account: %v", err)
	}

	wrongLogins(t, uc, 5)
	u := userOf(t, repo)
	if u.LockedUntil == nil {
		t.Fatal("account should be locked after 5 consecutive wrong passwords")
	}
	if d := time.Until(*u.LockedUntil); d < 14*time.Minute || d > 15*time.Minute+time.Second {
		t.Fatalf("lock should last about 15 minutes, got %v", d)
	}
}

// Kẻ tấn công thử đúng mật khẩu trong lúc khóa cũng không vào được, và nhận cùng một lỗi như sai mật khẩu.
func TestLogin_CorrectPasswordIsRejectedWhileLocked(t *testing.T) {
	uc, _, _ := setup(t)
	wrongLogins(t, uc, 5)

	_, err := uc.Login(context.Background(), LoginInput{Email: "a@b.com", Password: "secret123"})
	if !errors.Is(err, domain.ErrInvalidCredentials) {
		t.Fatalf("correct password while locked: got %v, want ErrInvalidCredentials", err)
	}
}

func TestLogin_AttemptsWhileLockedDoNotExtendTheLock(t *testing.T) {
	uc, repo, _ := setup(t)
	wrongLogins(t, uc, 5)
	before := *userOf(t, repo).LockedUntil

	wrongLogins(t, uc, 3)
	if after := *userOf(t, repo).LockedUntil; !after.Equal(before) {
		t.Fatalf("lock moved from %v to %v", before, after)
	}
}

func TestLogin_WorksAgainAfterLockExpires(t *testing.T) {
	uc, repo, _ := setup(t)
	wrongLogins(t, uc, 5)
	past := time.Now().Add(-time.Second)
	userOf(t, repo).LockedUntil = &past

	if _, err := uc.Login(context.Background(), LoginInput{Email: "a@b.com", Password: "secret123"}); err != nil {
		t.Fatalf("login after the lock expired: %v", err)
	}
	if u := userOf(t, repo); u.LockedUntil != nil || u.FailedLoginAttempts != 0 {
		t.Fatalf("successful login should clear the lock, got until=%v attempts=%d", u.LockedUntil, u.FailedLoginAttempts)
	}
}

func TestLogin_SuccessResetsFailedCounter(t *testing.T) {
	uc, repo, _ := setup(t)
	wrongLogins(t, uc, 4)
	if _, err := uc.Login(context.Background(), LoginInput{Email: "a@b.com", Password: "secret123"}); err != nil {
		t.Fatalf("login: %v", err)
	}
	if got := userOf(t, repo).FailedLoginAttempts; got != 0 {
		t.Fatalf("counter should be reset after a successful login, got %d", got)
	}

	// 4 lần sai nữa vẫn chưa khóa: bộ đếm phải bắt đầu lại từ 0
	wrongLogins(t, uc, 4)
	if _, err := uc.Login(context.Background(), LoginInput{Email: "a@b.com", Password: "secret123"}); err != nil {
		t.Fatalf("counter was not reset: account got locked early: %v", err)
	}
}

func TestLogin_UnknownEmailGetsTheSameError(t *testing.T) {
	uc, _, _ := setup(t)
	_, err := uc.Login(context.Background(), LoginInput{Email: "nobody@b.com", Password: "secret123"})
	if !errors.Is(err, domain.ErrInvalidCredentials) {
		t.Fatalf("unknown email: got %v, want ErrInvalidCredentials", err)
	}
}
