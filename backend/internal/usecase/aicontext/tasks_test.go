package aicontext

import (
	"strings"
	"testing"
	"time"
	"todo-backend/internal/domain"
)

var now = time.Date(2026, 7, 8, 9, 0, 0, 0, time.UTC)

func task(id string, priority domain.Priority, dueInDays *int) *domain.Task {
	t := &domain.Task{ID: id, Priority: priority}
	if dueInDays != nil {
		due := now.AddDate(0, 0, *dueInDays)
		t.DueDate = &due
	}
	return t
}

func days(n int) *int { return &n }

func ids(tasks []*domain.Task) string {
	out := make([]string, len(tasks))
	for i, t := range tasks {
		out[i] = t.ID
	}
	return strings.Join(out, ",")
}

func TestSelectTasks_KeepsEverythingInOrderWhenWithinLimit(t *testing.T) {
	in := []*domain.Task{task("a", domain.PriorityLow, nil), task("b", domain.PriorityHigh, days(-1))}
	if got := ids(SelectTasks(in, now, 2)); got != "a,b" {
		t.Fatalf("got %s, want a,b", got)
	}
}

func TestSelectTasks_PrefersOverdueThenDueSoonThenHighPriority(t *testing.T) {
	in := []*domain.Task{
		task("low-nodate", domain.PriorityLow, nil),
		task("low-later", domain.PriorityLow, days(60)),
		task("high-nodate", domain.PriorityHigh, nil),
		task("due-soon", domain.PriorityLow, days(3)),
		task("overdue", domain.PriorityLow, days(-10)),
		task("medium-later", domain.PriorityMedium, days(30)),
	}
	before := ids(in)

	if got, want := ids(SelectTasks(in, now, 4)), "overdue,due-soon,high-nodate,medium-later"; got != want {
		t.Fatalf("got %s, want %s", got, want)
	}
	if ids(in) != before {
		t.Fatalf("input slice must not be reordered, got %s", ids(in))
	}
}
