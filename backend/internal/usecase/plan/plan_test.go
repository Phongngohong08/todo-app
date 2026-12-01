package plan

import (
	"context"
	"errors"
	"fmt"
	"strings"
	"testing"
	"time"
	"todo-backend/internal/domain"
	"unicode/utf8"
)

type stubTaskRepo struct {
	domain.TaskRepository
	tasks []*domain.Task
}

func (s stubTaskRepo) List(ctx context.Context, userID string, f domain.TaskFilter) ([]*domain.Task, error) {
	var out []*domain.Task
	for _, t := range s.tasks {
		if f.Status == "" || t.Status == f.Status {
			out = append(out, t)
		}
	}
	return out, nil
}

type stubUserRepo struct{ domain.UserRepository }

func (stubUserRepo) GetPreferences(ctx context.Context, userID string) (*domain.UserPreferences, error) {
	return nil, nil
}

type countingPlanRepo struct{ saved int }

func (r *countingPlanRepo) Save(ctx context.Context, p *domain.DailyPlan) error {
	r.saved++
	return nil
}
func (r *countingPlanRepo) GetByDate(ctx context.Context, userID string, d time.Time) (*domain.DailyPlan, error) {
	return nil, nil
}

type countingAI struct {
	calls int
	got   []*domain.Task
}

func (a *countingAI) GenerateDailyPlan(ctx context.Context, tasks []*domain.Task, prefs *domain.UserPreferences, memories []*domain.MemoryItem, localTime string) ([]domain.PlanSlot, error) {
	a.calls++
	a.got = tasks
	return []domain.PlanSlot{{StartTime: "09:00", EndTime: "10:00", TaskID: tasks[0].ID, Title: tasks[0].Title}}, nil
}

func TestGenerate_NoActiveTasksSkipsAI(t *testing.T) {
	tasks := stubTaskRepo{tasks: []*domain.Task{{ID: "t1", Status: domain.StatusCompleted}}}
	plans := &countingPlanRepo{}
	ai := &countingAI{}
	uc := NewPlanUseCase(plans, tasks, stubUserRepo{}, nil, ai)

	plan, err := uc.Generate(context.Background(), "u1", time.Now(), "")
	if err != nil {
		t.Fatalf("generate: %v", err)
	}
	if ai.calls != 0 {
		t.Fatal("AI must not be called when there are no active tasks")
	}
	if plans.saved != 0 {
		t.Fatal("empty plan must not be saved (so it can be generated later when tasks exist)")
	}
	if plan.PlanData == nil || len(plan.PlanData) != 0 {
		t.Fatalf("expected empty (non-nil) plan data, got %#v", plan.PlanData)
	}

	has, err := uc.HasActiveTasks(context.Background(), "u1")
	if err != nil || has {
		t.Fatalf("HasActiveTasks = %v, %v; want false, nil", has, err)
	}
}

func TestGenerate_WithActiveTasksCallsAIAndSaves(t *testing.T) {
	tasks := stubTaskRepo{tasks: []*domain.Task{{ID: "t1", Title: "Viết báo cáo", Status: domain.StatusTodo}}}
	plans := &countingPlanRepo{}
	ai := &countingAI{}
	uc := NewPlanUseCase(plans, tasks, stubUserRepo{}, nil, ai)

	if _, err := uc.Generate(context.Background(), "u1", time.Now(), "10:00"); err != nil {
		t.Fatalf("generate: %v", err)
	}
	if ai.calls != 1 || plans.saved != 1 {
		t.Fatalf("expected 1 AI call and 1 save, got %d and %d", ai.calls, plans.saved)
	}
}

func (s stubTaskRepo) ListMyDay(ctx context.Context, userID string, day string) ([]*domain.Task, error) {
	var out []*domain.Task
	for _, t := range s.tasks {
		if t.Status == domain.StatusTodo && t.MyDay != nil && *t.MyDay == day {
			out = append(out, t)
		}
	}
	return out, nil
}

// Đã chọn "Ngày của tôi" → AI chỉ xếp các việc đó, không dồn mọi việc đang mở vào hôm nay.
func TestGenerate_UsesMyDayTasksWhenChosen(t *testing.T) {
	day := time.Date(2026, 7, 8, 0, 0, 0, 0, time.UTC)
	chosen := "2026-07-08"
	other := "2026-07-07"
	tasks := stubTaskRepo{tasks: []*domain.Task{
		{ID: "t1", Title: "Việc chọn hôm nay", Status: domain.StatusTodo, MyDay: &chosen},
		{ID: "t2", Title: "Việc khác", Status: domain.StatusTodo},
		{ID: "t3", Title: "Chọn hôm qua", Status: domain.StatusTodo, MyDay: &other},
	}}
	ai := &countingAI{}
	uc := NewPlanUseCase(&countingPlanRepo{}, tasks, stubUserRepo{}, nil, ai)

	if _, err := uc.Generate(context.Background(), "u1", day, "09:00"); err != nil {
		t.Fatalf("generate: %v", err)
	}
	if len(ai.got) != 1 || ai.got[0].ID != "t1" {
		t.Fatalf("expected only the My Day task, got %d tasks", len(ai.got))
	}
}

func TestNormalizeSlots(t *testing.T) {
	ok, err := normalizeSlots([]domain.PlanSlot{
		{StartTime: "10:00", EndTime: "11:00", Title: "B"},
		{StartTime: "9:00", EndTime: "10:00", Title: "A"},
	})
	if err != nil {
		t.Fatalf("valid slots rejected: %v", err)
	}
	if ok[0].Title != "A" || ok[0].StartTime != "09:00" {
		t.Fatalf("slots should be sorted and normalized, got %+v", ok)
	}

	bad := [][]domain.PlanSlot{
		{{StartTime: "10:00", EndTime: "09:00"}},                                             // kết thúc trước bắt đầu
		{{StartTime: "25:00", EndTime: "26:00"}},                                             // giờ không hợp lệ
		{{StartTime: "09:00", EndTime: "10:30"}, {StartTime: "10:00", EndTime: "11:00"}}, // chồng nhau
	}
	for i, slots := range bad {
		if _, err := normalizeSlots(slots); err == nil {
			t.Fatalf("case %d: expected validation error", i)
		}
	}
}

// fixedAI trả đúng danh sách khung giờ cho trước (mô phỏng đầu ra tùy ý của LLM).
type fixedAI struct {
	slots []domain.PlanSlot
	got   []*domain.Task
}

func (a *fixedAI) GenerateDailyPlan(ctx context.Context, tasks []*domain.Task, prefs *domain.UserPreferences, memories []*domain.MemoryItem, localTime string) ([]domain.PlanSlot, error) {
	a.got = tasks
	return a.slots, nil
}

func generateWith(t *testing.T, ai *fixedAI, tasks ...*domain.Task) (*domain.DailyPlan, *countingPlanRepo, error) {
	t.Helper()
	plans := &countingPlanRepo{}
	uc := NewPlanUseCase(plans, stubTaskRepo{tasks: tasks}, stubUserRepo{}, nil, ai)
	plan, err := uc.Generate(context.Background(), "u1", time.Now(), "")
	return plan, plans, err
}

func TestGenerate_DropsInvalidSlotsFromAI(t *testing.T) {
	ai := &fixedAI{slots: []domain.PlanSlot{
		{StartTime: "13:00", EndTime: "14:00", TaskID: "t2", Title: "B"},
		{StartTime: "9:00", EndTime: "10:00", TaskID: "t1", Title: "A"},
		{StartTime: "09:30", EndTime: "10:30", TaskID: "t2", Title: "chồng khung trước"},
		{StartTime: "10:00", EndTime: "11:00", TaskID: "ghost", Title: "id bịa"},
		{StartTime: "11:00", EndTime: "12:00", TaskID: "", Title: "không có id"},
		{StartTime: "15:00", EndTime: "14:00", TaskID: "t1", Title: "kết thúc trước bắt đầu"},
		{StartTime: "25:00", EndTime: "26:00", TaskID: "t1", Title: "giờ sai"},
	}}
	plan, plans, err := generateWith(t, ai,
		&domain.Task{ID: "t1", Title: "A", Status: domain.StatusTodo},
		&domain.Task{ID: "t2", Title: "B", Status: domain.StatusTodo})
	if err != nil {
		t.Fatalf("generate: %v", err)
	}
	var got []string
	for _, s := range plan.PlanData {
		got = append(got, s.StartTime+"-"+s.EndTime+" "+s.TaskID)
	}
	if want := "09:00-10:00 t1;13:00-14:00 t2"; strings.Join(got, ";") != want {
		t.Fatalf("got %q, want %q", strings.Join(got, ";"), want)
	}
	if plans.saved != 1 {
		t.Fatalf("expected the cleaned plan to be saved once, got %d", plans.saved)
	}
}

func TestGenerate_CleansSlotTitlesSoUserCanSaveEdits(t *testing.T) {
	ai := &fixedAI{slots: []domain.PlanSlot{
		{StartTime: "09:00", EndTime: "10:00", TaskID: "t1", Title: strings.Repeat("ệ", 400)},
		{StartTime: "10:00", EndTime: "11:00", TaskID: "t1", Title: " \x00 "},
	}}
	plan, _, err := generateWith(t, ai, &domain.Task{ID: "t1", Title: "Tên thật", Status: domain.StatusTodo})
	if err != nil {
		t.Fatalf("generate: %v", err)
	}
	long := plan.PlanData[0].Title
	if len(long) > 255 || !utf8.ValidString(long) || long == "" {
		t.Fatalf("title must be valid UTF-8 of at most 255 bytes, got %d bytes", len(long))
	}
	if plan.PlanData[1].Title != "Tên thật" {
		t.Fatalf("blank title should fall back to the task title, got %q", plan.PlanData[1].Title)
	}
	if _, err := normalizeSlots(plan.PlanData); err != nil {
		t.Fatalf("AI plan must pass the same validation as user edits: %v", err)
	}
}

func TestGenerate_RejectsPlanWithNoUsableSlot(t *testing.T) {
	ai := &fixedAI{slots: []domain.PlanSlot{{StartTime: "09:00", EndTime: "10:00", TaskID: "ghost"}}}
	_, plans, err := generateWith(t, ai, &domain.Task{ID: "t1", Status: domain.StatusTodo})
	if !errors.Is(err, domain.ErrAIUnavailable) {
		t.Fatalf("got error %v, want ErrAIUnavailable", err)
	}
	if plans.saved != 0 {
		t.Fatal("an unusable plan must not be saved, so it can be generated again")
	}
}

func TestGenerate_SendsLimitedTaskListToAI(t *testing.T) {
	var tasks []*domain.Task
	for i := 0; i < 150; i++ {
		tasks = append(tasks, &domain.Task{ID: fmt.Sprintf("t%d", i), Status: domain.StatusTodo})
	}
	ai := &fixedAI{slots: []domain.PlanSlot{
		{StartTime: "09:00", EndTime: "10:00", TaskID: "t0"},
		{StartTime: "10:00", EndTime: "11:00", TaskID: "t149"}, // không nằm trong danh sách đã gửi
	}}
	plan, _, err := generateWith(t, ai, tasks...)
	if err != nil {
		t.Fatalf("generate: %v", err)
	}
	if len(ai.got) != 100 {
		t.Fatalf("AI received %d tasks, want 100", len(ai.got))
	}
	if len(plan.PlanData) != 1 || plan.PlanData[0].TaskID != "t0" {
		t.Fatalf("slots must be checked against the list that was sent, got %+v", plan.PlanData)
	}
}
