package db

import (
	"context"
	"database/sql"
	"errors"
	"time"
	"todo-backend/internal/domain"

	"github.com/lib/pq"
)

// Mã lỗi Postgres khi vi phạm ràng buộc UNIQUE.
const pgUniqueViolation = "23505"

type PostgresUserRepository struct {
	db *sql.DB
}

func NewPostgresUserRepository(db *sql.DB) *PostgresUserRepository {
	return &PostgresUserRepository{db: db}
}

func (r *PostgresUserRepository) Create(ctx context.Context, user *domain.User) error {
	tx, err := r.db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()

	queryUser := `
		INSERT INTO users (id, email, password_hash, name, created_at, updated_at)
		VALUES ($1, $2, $3, $4, $5, $6)
	`
	_, err = tx.ExecContext(ctx, queryUser, user.ID, user.Email, user.PasswordHash, user.Name, user.CreatedAt, user.UpdatedAt)
	if err != nil {
		// Hai request đăng ký cùng email chạy song song: request sau vượt qua bước kiểm tra
		// GetByEmail nhưng bị ràng buộc UNIQUE chặn lại.
		var pqErr *pq.Error
		if errors.As(err, &pqErr) && pqErr.Code == pgUniqueViolation {
			return domain.ErrEmailExists
		}
		return err
	}

	queryPrefs := `
		INSERT INTO user_preferences (user_id, morning_start_time, evening_end_time, work_duration_preference, updated_at)
		VALUES ($1, $2, $3, $4, $5)
	`
	_, err = tx.ExecContext(ctx, queryPrefs, user.ID, "08:00", "18:00", 60, user.UpdatedAt)
	if err != nil {
		return err
	}

	return tx.Commit()
}

const userColumns = `id, email, password_hash, name, token_version, created_at, updated_at, failed_login_attempts, locked_until, deleted_at`

func (r *PostgresUserRepository) GetByID(ctx context.Context, id string) (*domain.User, error) {
	query := `SELECT ` + userColumns + ` FROM users WHERE id = $1`
	return r.scanUser(r.db.QueryRowContext(ctx, query, id))
}

func (r *PostgresUserRepository) GetByEmail(ctx context.Context, email string) (*domain.User, error) {
	query := `SELECT ` + userColumns + ` FROM users WHERE email = $1`
	return r.scanUser(r.db.QueryRowContext(ctx, query, email))
}

func (r *PostgresUserRepository) scanUser(row *sql.Row) (*domain.User, error) {
	var user domain.User
	var lockedUntil, deletedAt sql.NullTime
	err := row.Scan(&user.ID, &user.Email, &user.PasswordHash, &user.Name, &user.TokenVersion,
		&user.CreatedAt, &user.UpdatedAt, &user.FailedLoginAttempts, &lockedUntil, &deletedAt)
	if err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, nil
		}
		return nil, err
	}
	if lockedUntil.Valid {
		user.LockedUntil = &lockedUntil.Time
	}
	if deletedAt.Valid {
		user.DeletedAt = &deletedAt.Time
	}
	return &user, nil
}

func (r *PostgresUserRepository) RegisterFailedLogin(ctx context.Context, userID string, maxAttempts int, lockFor time.Duration) (bool, error) {
	// Mọi vế phải của UPDATE đọc giá trị CŨ của dòng, nên hai biểu thức CASE luôn cùng một quyết định.
	query := `
		UPDATE users SET
			failed_login_attempts = CASE WHEN failed_login_attempts + 1 >= $2 THEN 0 ELSE failed_login_attempts + 1 END,
			locked_until = CASE WHEN failed_login_attempts + 1 >= $2 THEN NOW() + $3::float8 * INTERVAL '1 second' ELSE locked_until END
		WHERE id = $1
		RETURNING failed_login_attempts = 0
	`
	var locked bool
	err := r.db.QueryRowContext(ctx, query, userID, maxAttempts, lockFor.Seconds()).Scan(&locked)
	if errors.Is(err, sql.ErrNoRows) {
		return false, nil
	}
	return locked, err
}

func (r *PostgresUserRepository) ResetFailedLogins(ctx context.Context, userID string) error {
	_, err := r.db.ExecContext(ctx,
		`UPDATE users SET failed_login_attempts = 0, locked_until = NULL WHERE id = $1`, userID)
	return err
}

func (r *PostgresUserRepository) UpdatePasswordAndIncrementVersion(ctx context.Context, userID, passwordHash string) error {
	query := `
		UPDATE users SET password_hash = $1, token_version = token_version + 1,
			failed_login_attempts = 0, locked_until = NULL, updated_at = $2
		WHERE id = $3
	`
	res, err := r.db.ExecContext(ctx, query, passwordHash, time.Now(), userID)
	if err != nil {
		return err
	}
	if n, err := res.RowsAffected(); err == nil && n == 0 {
		return sql.ErrNoRows
	}
	return nil
}

func (r *PostgresUserRepository) ListActiveUserIDs(ctx context.Context, since time.Time) ([]string, error) {
	// Tài khoản đang chờ xóa không được job ngầm xử lý nữa (không gửi dữ liệu của họ sang AI).
	query := `
		SELECT active.user_id FROM (
			SELECT user_id FROM task_logs WHERE created_at >= $1
			UNION
			SELECT user_id FROM chat_messages WHERE created_at >= $1
		) AS active
		JOIN users u ON u.id = active.user_id
		WHERE u.deleted_at IS NULL
	`
	rows, err := r.db.QueryContext(ctx, query, since)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	var ids []string
	for rows.Next() {
		var id string
		if err := rows.Scan(&id); err != nil {
			return nil, err
		}
		ids = append(ids, id)
	}
	return ids, rows.Err()
}

func (r *PostgresUserRepository) MarkDeleted(ctx context.Context, userID string) error {
	query := `
		UPDATE users SET deleted_at = NOW(), token_version = token_version + 1, updated_at = NOW()
		WHERE id = $1 AND deleted_at IS NULL
	`
	_, err := r.db.ExecContext(ctx, query, userID)
	return err
}

func (r *PostgresUserRepository) ListDeletedBefore(ctx context.Context, cutoff time.Time) ([]string, error) {
	rows, err := r.db.QueryContext(ctx, `SELECT id FROM users WHERE deleted_at IS NOT NULL AND deleted_at < $1`, cutoff)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	var ids []string
	for rows.Next() {
		var id string
		if err := rows.Scan(&id); err != nil {
			return nil, err
		}
		ids = append(ids, id)
	}
	return ids, rows.Err()
}

func (r *PostgresUserRepository) HardDelete(ctx context.Context, userID string) error {
	// Điều kiện deleted_at IS NOT NULL là chốt an toàn: lệnh này không bao giờ xóa tài khoản đang hoạt động.
	_, err := r.db.ExecContext(ctx, `DELETE FROM users WHERE id = $1 AND deleted_at IS NOT NULL`, userID)
	return err
}

func (r *PostgresUserRepository) IncrementTokenVersion(ctx context.Context, userID string) error {
	query := `UPDATE users SET token_version = token_version + 1, updated_at = $1 WHERE id = $2`
	_, err := r.db.ExecContext(ctx, query, time.Now(), userID)
	return err
}

func (r *PostgresUserRepository) RevokeRefreshToken(ctx context.Context, jti, userID string, expiresAt time.Time) error {
	query := `INSERT INTO revoked_refresh_tokens (jti, user_id, expires_at) VALUES ($1, $2, $3) ON CONFLICT (jti) DO NOTHING`
	_, err := r.db.ExecContext(ctx, query, jti, userID, expiresAt)
	return err
}

func (r *PostgresUserRepository) IsRefreshTokenRevoked(ctx context.Context, jti string) (bool, error) {
	var exists bool
	err := r.db.QueryRowContext(ctx, `SELECT EXISTS(SELECT 1 FROM revoked_refresh_tokens WHERE jti = $1)`, jti).Scan(&exists)
	return exists, err
}

func (r *PostgresUserRepository) PurgeExpiredRevocations(ctx context.Context, now time.Time) error {
	_, err := r.db.ExecContext(ctx, `DELETE FROM revoked_refresh_tokens WHERE expires_at < $1`, now)
	return err
}

func (r *PostgresUserRepository) GetPreferences(ctx context.Context, userID string) (*domain.UserPreferences, error) {
	query := `
		SELECT user_id, morning_start_time, evening_end_time, work_duration_preference, daily_goal, days_off, updated_at
		FROM user_preferences
		WHERE user_id = $1
	`
	row := r.db.QueryRowContext(ctx, query, userID)

	var prefs domain.UserPreferences
	err := row.Scan(&prefs.UserID, &prefs.MorningStartTime, &prefs.EveningEndTime, &prefs.WorkDurationPreference, &prefs.DailyGoal, &prefs.DaysOff, &prefs.UpdatedAt)
	if err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, nil
		}
		return nil, err
	}

	return &prefs, nil
}

func (r *PostgresUserRepository) UpdatePreferences(ctx context.Context, prefs *domain.UserPreferences) error {
	query := `
		UPDATE user_preferences
		SET morning_start_time = $1, evening_end_time = $2, work_duration_preference = $3, updated_at = $4,
			daily_goal = $6, days_off = $7
		WHERE user_id = $5
	`
	_, err := r.db.ExecContext(ctx, query, prefs.MorningStartTime, prefs.EveningEndTime, prefs.WorkDurationPreference, prefs.UpdatedAt, prefs.UserID, prefs.DailyGoal, prefs.DaysOff)
	return err
}
