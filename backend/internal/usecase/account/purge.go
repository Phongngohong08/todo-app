// Package account lo vòng đời tài khoản ngoài phạm vi đăng nhập: xóa hẳn tài khoản đã hết thời gian chờ.
package account

import (
	"context"
	"errors"
	"fmt"
	"time"
	"todo-backend/internal/domain"
)

// Purger xóa hẳn dữ liệu của tài khoản đã yêu cầu xóa quá thời gian giữ.
type Purger struct {
	users     domain.UserRepository
	memories  domain.MemoryRepository
	retention time.Duration
}

func NewPurger(users domain.UserRepository, memories domain.MemoryRepository, retention time.Duration) *Purger {
	return &Purger{users: users, memories: memories, retention: retention}
}

// PurgeDue xóa hẳn mọi tài khoản đã đánh dấu xóa trước now-retention. Trả về số tài khoản đã xóa.
//
// Thứ tự bắt buộc: xóa trí nhớ trong Qdrant TRƯỚC, rồi mới xóa dòng users (các bảng Postgres tự xóa theo cascade).
// Nếu xóa trước ở Postgres mà Qdrant lỗi thì không còn cách nào biết trí nhớ mồ côi thuộc về ai. Tài khoản nào
// lỗi được giữ lại để thử lần sau; các tài khoản khác vẫn được xử lý.
func (p *Purger) PurgeDue(ctx context.Context, now time.Time) (int, error) {
	ids, err := p.users.ListDeletedBefore(ctx, now.Add(-p.retention))
	if err != nil {
		return 0, fmt.Errorf("list deleted accounts: %w", err)
	}

	purged := 0
	var failures []error
	for _, id := range ids {
		if err := p.memories.DeleteAllByUser(ctx, id); err != nil {
			failures = append(failures, fmt.Errorf("delete memories of user %s: %w", id, err))
			continue
		}
		if err := p.users.HardDelete(ctx, id); err != nil {
			failures = append(failures, fmt.Errorf("delete user %s: %w", id, err))
			continue
		}
		purged++
	}
	return purged, errors.Join(failures...)
}
