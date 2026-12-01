// Package aicontext chọn dữ liệu của người dùng được đưa vào prompt AI. Dùng chung cho request HTTP và job nền.
package aicontext

import (
	"sort"
	"time"
	"todo-backend/internal/domain"
)

// MaxPromptTasks là trần số task gửi sang AI trong một lời gọi — giữ chi phí token có giới hạn.
const MaxPromptTasks = 100

// dueSoonWindow: task đến hạn trong khoảng này được coi là "sắp đến hạn".
const dueSoonWindow = 7 * 24 * time.Hour

// SelectTasks trả về tối đa limit task đáng đưa vào prompt nhất. Chưa vượt limit thì giữ nguyên danh sách.
// Vượt limit thì ưu tiên: quá hạn / sắp đến hạn → ưu tiên cao → còn lại; trong mỗi nhóm, hạn sớm hơn đứng trước
// (không có hạn đứng sau). Không sửa slice đầu vào.
func SelectTasks(tasks []*domain.Task, now time.Time, limit int) []*domain.Task {
	if len(tasks) <= limit {
		return tasks
	}
	soon := now.Add(dueSoonWindow)
	tier := func(t *domain.Task) int {
		switch {
		case t.DueDate != nil && !t.DueDate.After(soon):
			return 0
		case t.Priority == domain.PriorityHigh:
			return 1
		default:
			return 2
		}
	}

	sorted := append([]*domain.Task(nil), tasks...)
	sort.SliceStable(sorted, func(i, j int) bool {
		a, b := sorted[i], sorted[j]
		if ta, tb := tier(a), tier(b); ta != tb {
			return ta < tb
		}
		if a.DueDate == nil || b.DueDate == nil {
			return a.DueDate != nil
		}
		return a.DueDate.Before(*b.DueDate)
	})
	return sorted[:limit]
}
