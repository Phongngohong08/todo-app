package auth

import (
	"context"
	"errors"
	"log/slog"
	"strings"
	"time"
	"todo-backend/internal/domain"

	"github.com/golang-jwt/jwt/v5"
	"github.com/google/uuid"
	"golang.org/x/crypto/bcrypt"
)

const (
	tokenTypeAccess  = "access"
	tokenTypeRefresh = "refresh"

	// bcrypt chỉ dùng 72 byte đầu của mật khẩu (Go trả lỗi nếu dài hơn) — chặn sớm thành lỗi 400.
	maxPasswordBytes = 72

	// Khóa tài khoản: 5 lần sai liên tiếp → từ chối đăng nhập 15 phút (mục 1).
	maxFailedLogins = 5
	lockDuration    = 15 * time.Minute

	// AccountRetention: tài khoản đã yêu cầu xóa được giữ bấy lâu rồi mới xóa hẳn (mục 11).
	AccountRetention = 30 * 24 * time.Hour
)

type AuthUseCase struct {
	userRepo        domain.UserRepository
	jwtSecret       string
	accessTokenTTL  time.Duration
	refreshTokenTTL time.Duration
}

func NewAuthUseCase(userRepo domain.UserRepository, jwtSecret string, accessTokenTTL, refreshTokenTTL time.Duration) *AuthUseCase {
	// Fallback an toàn nếu cấu hình TTL bị bỏ trống
	if accessTokenTTL <= 0 {
		accessTokenTTL = 15 * time.Minute
	}
	if refreshTokenTTL <= 0 {
		refreshTokenTTL = 30 * 24 * time.Hour
	}
	return &AuthUseCase{
		userRepo:        userRepo,
		jwtSecret:       jwtSecret,
		accessTokenTTL:  accessTokenTTL,
		refreshTokenTTL: refreshTokenTTL,
	}
}

// Độ dài và độ mạnh mật khẩu kiểm trong validatePassword (cần thông báo tiếng Việt rõ ràng), không đặt ở thẻ binding.
type RegisterInput struct {
	Email    string `json:"email" binding:"required,email,max=255"`
	Password string `json:"password" binding:"required"`
	Name     string `json:"name" binding:"required,max=100"`
}

type LoginInput struct {
	Email    string `json:"email" binding:"required,email,max=255"`
	Password string `json:"password" binding:"required"`
}

type DeleteAccountInput struct {
	Password string `json:"password" binding:"required,max=128"`
}

type ChangePasswordInput struct {
	CurrentPassword string `json:"current_password" binding:"required,max=128"`
	NewPassword     string `json:"new_password" binding:"required,max=128"`
}

type AuthResponse struct {
	Token        string       `json:"token"`         // access token
	RefreshToken string       `json:"refresh_token"` // dùng để lấy access token mới khi hết hạn
	ExpiresIn    int64        `json:"expires_in"`    // access token TTL, tính bằng giây
	User         *domain.User `json:"user"`
}

func (u *AuthUseCase) Register(ctx context.Context, input RegisterInput) (*domain.User, error) {
	if err := validatePassword(input.Password); err != nil {
		return nil, err
	}
	name := strings.TrimSpace(input.Name)
	if name == "" {
		return nil, domain.NewValidationError("Tên không được để trống")
	}

	existing, err := u.userRepo.GetByEmail(ctx, input.Email)
	if err != nil {
		return nil, err
	}
	if existing != nil {
		return nil, domain.ErrEmailExists
	}

	hashedPassword, err := bcrypt.GenerateFromPassword([]byte(input.Password), bcrypt.DefaultCost)
	if err != nil {
		return nil, err
	}

	now := time.Now()
	user := &domain.User{
		ID:           uuid.New().String(),
		Email:        input.Email,
		PasswordHash: string(hashedPassword),
		Name:         name,
		CreatedAt:    now,
		UpdatedAt:    now,
	}

	err = u.userRepo.Create(ctx, user)
	if err != nil {
		return nil, err
	}

	return user, nil
}

func (u *AuthUseCase) Login(ctx context.Context, input LoginInput) (*AuthResponse, error) {
	user, err := u.userRepo.GetByEmail(ctx, input.Email)
	if err != nil {
		return nil, err
	}
	// Tài khoản đang chờ xóa được trả lỗi y như không tồn tại.
	if user == nil || user.DeletedAt != nil {
		return nil, domain.ErrInvalidCredentials
	}
	// Đang bị khóa: từ chối kể cả khi mật khẩu đúng. Cùng thông báo với sai email/mật khẩu để không lộ trạng thái.
	if isLocked(user) {
		return nil, domain.ErrInvalidCredentials
	}

	if bcrypt.CompareHashAndPassword([]byte(user.PasswordHash), []byte(input.Password)) != nil {
		if err := u.recordFailedLogin(ctx, user.ID); err != nil {
			return nil, err
		}
		return nil, domain.ErrInvalidCredentials
	}

	if user.FailedLoginAttempts > 0 || user.LockedUntil != nil {
		if err := u.userRepo.ResetFailedLogins(ctx, user.ID); err != nil {
			return nil, err
		}
	}
	return u.buildAuthResponse(user)
}

func isLocked(user *domain.User) bool {
	return user.LockedUntil != nil && time.Now().Before(*user.LockedUntil)
}

// recordFailedLogin đếm một lần nhập sai mật khẩu và ghi log khi tài khoản vừa bị khóa.
func (u *AuthUseCase) recordFailedLogin(ctx context.Context, userID string) error {
	locked, err := u.userRepo.RegisterFailedLogin(ctx, userID, maxFailedLogins, lockDuration)
	if err != nil {
		return err
	}
	if locked {
		slog.Warn("auth.account.locked", "user_id", userID, "minutes", int(lockDuration.Minutes()))
	}
	return nil
}

// confirmPassword xác nhận lại mật khẩu của người đang đăng nhập trước một thao tác nhạy cảm.
// Sai trả lỗi 400 (không phải 401) để app không hiểu nhầm là hết phiên. Lần sai được đếm chung với đăng nhập,
// nên kẻ có access token bị đánh cắp không thử mật khẩu vô hạn được.
func (u *AuthUseCase) confirmPassword(ctx context.Context, userID, password, wrongMessage string) (*domain.User, error) {
	user, err := u.userRepo.GetByID(ctx, userID)
	if err != nil {
		return nil, err
	}
	if user == nil || user.DeletedAt != nil {
		return nil, domain.ErrInvalidToken
	}
	wrong := domain.NewValidationError(wrongMessage)
	if isLocked(user) {
		return nil, wrong
	}
	if bcrypt.CompareHashAndPassword([]byte(user.PasswordHash), []byte(password)) != nil {
		if err := u.recordFailedLogin(ctx, user.ID); err != nil {
			return nil, err
		}
		return nil, wrong
	}
	return user, nil
}

// DeleteAccount đánh dấu xóa tài khoản sau khi xác nhận mật khẩu: chặn đăng nhập và thu hồi mọi refresh token
// ngay; dữ liệu bị xóa hẳn sau AccountRetention (xem usecase/account). Trả về thời điểm sẽ xóa hẳn.
// Access token đã phát vẫn dùng được tới khi hết ACCESS_TOKEN_TTL.
func (u *AuthUseCase) DeleteAccount(ctx context.Context, userID, password string) (time.Time, error) {
	user, err := u.confirmPassword(ctx, userID, password, "Mật khẩu không đúng")
	if err != nil {
		return time.Time{}, err
	}
	if err := u.userRepo.MarkDeleted(ctx, user.ID); err != nil {
		return time.Time{}, err
	}
	return time.Now().Add(AccountRetention), nil
}

// ChangePassword đổi mật khẩu cho người đang đăng nhập: bắt buộc nhập đúng mật khẩu hiện tại, vô hiệu hóa mọi
// phiên khác (tăng token_version) và trả cặp token mới cho thiết bị đang dùng.
func (u *AuthUseCase) ChangePassword(ctx context.Context, userID, currentPassword, newPassword string) (*AuthResponse, error) {
	user, err := u.confirmPassword(ctx, userID, currentPassword, "Mật khẩu hiện tại không đúng")
	if err != nil {
		return nil, err
	}
	if err := validatePassword(newPassword); err != nil {
		return nil, err
	}
	if newPassword == currentPassword {
		return nil, domain.NewValidationError("Mật khẩu mới phải khác mật khẩu hiện tại")
	}

	hash, err := bcrypt.GenerateFromPassword([]byte(newPassword), bcrypt.DefaultCost)
	if err != nil {
		return nil, err
	}
	if err := u.userRepo.UpdatePasswordAndIncrementVersion(ctx, user.ID, string(hash)); err != nil {
		return nil, err
	}
	user, err = u.userRepo.GetByID(ctx, userID) // lấy token_version mới
	if err != nil {
		return nil, err
	}
	if user == nil {
		return nil, domain.ErrInvalidToken
	}
	return u.buildAuthResponse(user)
}

// Refresh đổi một refresh token hợp lệ lấy cặp access/refresh token mới (sliding expiration).
func (u *AuthUseCase) Refresh(ctx context.Context, refreshToken string) (*AuthResponse, error) {
	user, _, err := u.userFromRefreshToken(ctx, refreshToken)
	if err != nil {
		return nil, err
	}
	return u.buildAuthResponse(user)
}

// Logout thu hồi refresh token.
//   - allDevices = false: chỉ thu hồi token này (đăng xuất thiết bị đang dùng) — theo jti.
//     Token phát trước khi có jti không thu hồi riêng được → rơi về thu hồi tất cả cho chắc.
//   - allDevices = true:  tăng token_version → mọi refresh token đã phát đều vô hiệu.
//
// Token không hợp lệ/đã hết hạn thì coi như đã đăng xuất (idempotent). Access token đang còn hạn
// vẫn dùng được tới khi hết ACCESS_TOKEN_TTL — vì vậy TTL đó nên ngắn.
func (u *AuthUseCase) Logout(ctx context.Context, refreshToken string, allDevices bool) error {
	user, claims, err := u.userFromRefreshToken(ctx, refreshToken)
	if errors.Is(err, domain.ErrInvalidToken) {
		return nil
	}
	if err != nil {
		return err
	}
	if allDevices || claims.jti == "" {
		return u.userRepo.IncrementTokenVersion(ctx, user.ID)
	}
	return u.userRepo.RevokeRefreshToken(ctx, claims.jti, user.ID, claims.expiresAt)
}

// userFromRefreshToken xác thực refresh token (chữ ký, hạn, loại, version, danh sách thu hồi)
// và trả về user sở hữu.
func (u *AuthUseCase) userFromRefreshToken(ctx context.Context, refreshToken string) (*domain.User, *tokenClaims, error) {
	claims, err := u.parseToken(refreshToken)
	if err != nil {
		return nil, nil, domain.ErrInvalidToken
	}
	if claims.tokenType != tokenTypeRefresh {
		return nil, nil, domain.ErrInvalidToken
	}

	user, err := u.userRepo.GetByID(ctx, claims.userID)
	if err != nil {
		return nil, nil, err
	}
	if user == nil || user.DeletedAt != nil {
		return nil, nil, domain.ErrInvalidToken
	}
	// Token phát trước lần "đăng xuất mọi thiết bị" gần nhất → đã bị thu hồi.
	if claims.version != user.TokenVersion {
		return nil, nil, domain.ErrInvalidToken
	}
	// Thiết bị này đã đăng xuất riêng.
	if claims.jti != "" {
		revoked, err := u.userRepo.IsRefreshTokenRevoked(ctx, claims.jti)
		if err != nil {
			return nil, nil, err
		}
		if revoked {
			return nil, nil, domain.ErrInvalidToken
		}
	}
	return user, claims, nil
}

// buildAuthResponse sinh cặp access + refresh token cho user.
func (u *AuthUseCase) buildAuthResponse(user *domain.User) (*AuthResponse, error) {
	accessToken, err := u.generateToken(user.ID, tokenTypeAccess, u.accessTokenTTL, nil)
	if err != nil {
		return nil, err
	}
	refreshToken, err := u.generateToken(user.ID, tokenTypeRefresh, u.refreshTokenTTL, &user.TokenVersion)
	if err != nil {
		return nil, err
	}

	return &AuthResponse{
		Token:        accessToken,
		RefreshToken: refreshToken,
		ExpiresIn:    int64(u.accessTokenTTL.Seconds()),
		User:         user,
	}, nil
}

// generateToken tạo một JWT HS256 với claim sub (userID), typ (loại token), exp và — với refresh token —
// ver (thu hồi mọi thiết bị) + jti (thu hồi riêng thiết bị này).
func (u *AuthUseCase) generateToken(userID, tokenType string, ttl time.Duration, version *int) (string, error) {
	claims := jwt.MapClaims{
		"sub": userID,
		"typ": tokenType,
		"exp": time.Now().Add(ttl).Unix(),
	}
	if version != nil {
		claims["ver"] = *version
	}
	if tokenType == tokenTypeRefresh {
		claims["jti"] = uuid.New().String()
	}
	token := jwt.NewWithClaims(jwt.SigningMethodHS256, claims)
	return token.SignedString([]byte(u.jwtSecret))
}

type tokenClaims struct {
	userID    string
	tokenType string
	version   int
	jti       string    // chỉ có ở refresh token phát sau migration 000008
	expiresAt time.Time
}

// parseToken xác thực chữ ký + hạn dùng, trả về các claim cần dùng.
func (u *AuthUseCase) parseToken(tokenString string) (*tokenClaims, error) {
	token, err := jwt.Parse(tokenString, func(t *jwt.Token) (any, error) {
		if _, ok := t.Method.(*jwt.SigningMethodHMAC); !ok {
			return nil, errors.New("unexpected signing method")
		}
		return []byte(u.jwtSecret), nil
	})
	if err != nil {
		return nil, err
	}

	claims, ok := token.Claims.(jwt.MapClaims)
	if !ok || !token.Valid {
		return nil, errors.New("invalid token")
	}

	userID, ok := claims["sub"].(string)
	if !ok {
		return nil, errors.New("invalid subject claim")
	}
	// typ có thể vắng ở token cũ; coi như access để không phá phiên đang đăng nhập
	tokenType, _ := claims["typ"].(string)
	if tokenType == "" {
		tokenType = tokenTypeAccess
	}
	// ver vắng ở refresh token phát trước khi có cơ chế thu hồi → coi là 0 (khớp token_version mặc định)
	version := 0
	if v, ok := claims["ver"].(float64); ok {
		version = int(v)
	}
	jti, _ := claims["jti"].(string)
	var expiresAt time.Time
	if exp, err := claims.GetExpirationTime(); err == nil && exp != nil {
		expiresAt = exp.Time
	}
	return &tokenClaims{userID: userID, tokenType: tokenType, version: version, jti: jti, expiresAt: expiresAt}, nil
}

// VerifyToken dùng cho middleware: chỉ chấp nhận access token.
func (u *AuthUseCase) VerifyToken(tokenString string) (string, error) {
	claims, err := u.parseToken(tokenString)
	if err != nil {
		return "", domain.ErrInvalidToken
	}
	if claims.tokenType != tokenTypeAccess {
		return "", domain.ErrInvalidToken
	}
	return claims.userID, nil
}
