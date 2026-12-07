package worker

import (
	"context"
	"log/slog"
	"time"
)

// AccountPurger xóa hẳn các tài khoản đã hết thời gian chờ (xem usecase/account).
type AccountPurger interface {
	PurgeDue(ctx context.Context, now time.Time) (int, error)
}

// RunAccountPurge chạy purger ngay khi khởi động rồi lặp mỗi every, cho tới khi ctx bị hủy.
// Tách khỏi Scheduler (scheduler.go) vì không phụ thuộc giờ trong ngày và chạy lặp lại vẫn an toàn.
func RunAccountPurge(ctx context.Context, purger AccountPurger, every time.Duration) {
	ticker := time.NewTicker(every)
	defer ticker.Stop()

	for {
		n, err := purger.PurgeDue(ctx, time.Now())
		if err != nil {
			slog.Error("account.purge.failed", "error", err.Error())
		}
		if n > 0 {
			slog.Info("account.purge.done", "accounts", n)
		}
		select {
		case <-ctx.Done():
			return
		case <-ticker.C:
		}
	}
}
