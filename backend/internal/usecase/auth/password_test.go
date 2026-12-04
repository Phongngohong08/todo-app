package auth

import (
	"context"
	"errors"
	"strings"
	"testing"
	"time"
	"todo-backend/internal/domain"

	"golang.org/x/crypto/bcrypt"
)

func TestValidatePassword(t *testing.T) {
	cases := []struct {
		name     string
		password string
		ok       bool
	}{
		{"7 characters", "abcd123", false},
		{"8 characters", "k7#Vq2mZ", true},
		{"8 multibyte characters count as characters", "mậtkhẩu", false}, // 7 ký tự
		{"8 multibyte characters", "mậtkhẩu1", true},
		{"common password", "12345678", false},
		{"common password, different case", "PassWord123", false},
		{"common Vietnamese password", "matkhau123", false},
		{"one character repeated", "xxxxxxxxxx", false},
		{"passphrase", "correct horse battery staple", true},
		{"72 bytes", strings.Repeat("a1", 36), true},
		{"73 bytes", strings.Repeat("a1", 36) + "b", false},
	}
	for _, tc := range cases {
		err := validatePassword(tc.password)
		var ve *domain.ValidationError
		if tc.ok && err != nil {
			t.Errorf("%s: unexpected error %v", tc.name, err)
		}
		if !tc.ok && !errors.As(err, &ve) {
			t.Errorf("%s: expected ValidationError, got %v", tc.name, err)
		}
	}
}

// Danh sách chỉ có tác dụng nếu khóa khớp cách tra cứu (viết thường) và dài tối thiểu (ngắn hơn đã bị chặn rồi).
func TestCommonPasswordsListIsNormalized(t *testing.T) {
	for p := range commonPasswords {
		if p != strings.ToLower(p) {
			t.Errorf("%q must be lower-case or it can never match", p)
		}
		if len(p) < minPasswordChars {
			t.Errorf("%q is shorter than the minimum length, so it is redundant", p)
		}
	}
}

func TestRegister_AppliesPasswordPolicy(t *testing.T) {
	uc := NewAuthUseCase(newMockUserRepo(), testSecret, 0, 0)
	for _, weak := range []string{"123456", "1234567", "12345678", "password"} {
		_, err := uc.Register(context.Background(), RegisterInput{Email: "x@y.com", Password: weak, Name: "X"})
		var ve *domain.ValidationError
		if !errors.As(err, &ve) {
			t.Errorf("password %q: expected ValidationError, got %v", weak, err)
		}
	}
	if _, err := uc.Register(context.Background(), RegisterInput{Email: "x@y.com", Password: "k7#Vq2mZ", Name: "X"}); err != nil {
		t.Fatalf("strong password rejected: %v", err)
	}
}

// Chính sách không áp khi đăng nhập: tài khoản tạo từ trước với mật khẩu yếu vẫn vào được.
func TestLogin_DoesNotApplyPasswordPolicy(t *testing.T) {
	repo := newMockUserRepo()
	hash, err := bcrypt.GenerateFromPassword([]byte("123456"), bcrypt.MinCost)
	if err != nil {
		t.Fatal(err)
	}
	repo.byID["old"] = &domain.User{ID: "old", Email: "old@b.com", PasswordHash: string(hash)}
	uc := NewAuthUseCase(repo, testSecret, 0, 0)

	if _, err := uc.Login(context.Background(), LoginInput{Email: "old@b.com", Password: "123456"}); err != nil {
		t.Fatalf("an existing account with a weak password must still be able to log in: %v", err)
	}
}

// ── Đổi mật khẩu (mục 4) ─────────────────────────────────────────────────────

func idOf(t *testing.T, repo *mockUserRepo) string { return userOf(t, repo).ID }

func TestChangePassword_KeepsThisDeviceAndRevokesOthers(t *testing.T) {
	uc, repo, deviceA := setup(t)
	ctx := context.Background()
	deviceB, err := uc.Login(ctx, LoginInput{Email: "a@b.com", Password: "secret123"})
	if err != nil {
		t.Fatal(err)
	}

	res, err := uc.ChangePassword(ctx, idOf(t, repo), "secret123", "n3w-Passw0rd!")
	if err != nil {
		t.Fatalf("change password: %v", err)
	}

	// Thiết bị đang dùng nhận cặp token mới và vẫn đăng nhập
	if _, err := uc.Refresh(ctx, res.RefreshToken); err != nil {
		t.Fatalf("the device that changed the password must stay signed in: %v", err)
	}
	if _, err := uc.VerifyToken(res.Token); err != nil {
		t.Fatalf("new access token should verify: %v", err)
	}
	// Mọi phiên cũ bị từ chối ở lần refresh kế tiếp
	for name, old := range map[string]*AuthResponse{"this device, old token": deviceA, "other device": deviceB} {
		if _, err := uc.Refresh(ctx, old.RefreshToken); !errors.Is(err, domain.ErrInvalidToken) {
			t.Errorf("%s: refresh should fail with ErrInvalidToken, got %v", name, err)
		}
	}

	// Mật khẩu cũ hết tác dụng, mật khẩu mới dùng được
	if _, err := uc.Login(ctx, LoginInput{Email: "a@b.com", Password: "secret123"}); !errors.Is(err, domain.ErrInvalidCredentials) {
		t.Fatalf("old password should be rejected, got %v", err)
	}
	if _, err := uc.Login(ctx, LoginInput{Email: "a@b.com", Password: "n3w-Passw0rd!"}); err != nil {
		t.Fatalf("new password should work: %v", err)
	}
}

func TestChangePassword_RejectsBadInputWithoutChangingAnything(t *testing.T) {
	uc, repo, res := setup(t)
	ctx := context.Background()
	id := idOf(t, repo)

	cases := []struct{ name, current, next, wantMsg string }{
		{"wrong current password", "not-my-password", "n3w-Passw0rd!", "Mật khẩu hiện tại không đúng"},
		{"weak new password", "secret123", "12345678", "Mật khẩu này quá dễ đoán. Hãy chọn mật khẩu khác"},
		{"new password too short", "secret123", "abc", "Mật khẩu phải có ít nhất 8 ký tự"},
		{"same as current", "secret123", "secret123", "Mật khẩu mới phải khác mật khẩu hiện tại"},
	}
	for _, tc := range cases {
		_, err := uc.ChangePassword(ctx, id, tc.current, tc.next)
		var ve *domain.ValidationError
		if !errors.As(err, &ve) {
			t.Errorf("%s: expected ValidationError (HTTP 400, not 401), got %v", tc.name, err)
			continue
		}
		if ve.Message != tc.wantMsg {
			t.Errorf("%s: message %q, want %q", tc.name, ve.Message, tc.wantMsg)
		}
	}

	if _, err := uc.Refresh(ctx, res.RefreshToken); err != nil {
		t.Fatalf("a rejected change must not sign the user out: %v", err)
	}
	if _, err := uc.Login(ctx, LoginInput{Email: "a@b.com", Password: "secret123"}); err != nil {
		t.Fatalf("password must be unchanged: %v", err)
	}
}

func TestChangePassword_UnknownUser(t *testing.T) {
	uc, _, _ := setup(t)
	_, err := uc.ChangePassword(context.Background(), "no-such-user", "secret123", "n3w-Passw0rd!")
	if !errors.Is(err, domain.ErrInvalidToken) {
		t.Fatalf("got %v, want ErrInvalidToken", err)
	}
}

// Kẻ cầm access token bị đánh cắp không được thử mật khẩu hiện tại vô hạn: lần sai tính chung với đăng nhập.
func TestChangePassword_WrongCurrentPasswordCountsTowardsLockout(t *testing.T) {
	uc, repo, _ := setup(t)
	ctx := context.Background()
	id := idOf(t, repo)

	for i := 0; i < 5; i++ {
		_, _ = uc.ChangePassword(ctx, id, "guess", "n3w-Passw0rd!")
	}
	if userOf(t, repo).LockedUntil == nil {
		t.Fatal("5 wrong current passwords should lock the account")
	}
	if _, err := uc.ChangePassword(ctx, id, "secret123", "n3w-Passw0rd!"); err == nil {
		t.Fatal("changing the password must be refused while the account is locked")
	}
	if _, err := uc.Login(ctx, LoginInput{Email: "a@b.com", Password: "secret123"}); !errors.Is(err, domain.ErrInvalidCredentials) {
		t.Fatalf("login must also be refused while locked, got %v", err)
	}

	past := time.Now().Add(-time.Second)
	userOf(t, repo).LockedUntil = &past
	if _, err := uc.ChangePassword(ctx, id, "secret123", "n3w-Passw0rd!"); err != nil {
		t.Fatalf("change after the lock expired: %v", err)
	}
}
