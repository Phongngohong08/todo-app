package account

import (
	"context"
	"errors"
	"slices"
	"testing"
	"time"
	"todo-backend/internal/domain"
)

type fakeUsers struct {
	domain.UserRepository
	deletedAt map[string]time.Time
	log       *[]string
}

func (f *fakeUsers) ListDeletedBefore(ctx context.Context, cutoff time.Time) ([]string, error) {
	var ids []string
	for id, at := range f.deletedAt {
		if at.Before(cutoff) {
			ids = append(ids, id)
		}
	}
	slices.Sort(ids)
	return ids, nil
}

func (f *fakeUsers) HardDelete(ctx context.Context, id string) error {
	*f.log = append(*f.log, "user:"+id)
	delete(f.deletedAt, id)
	return nil
}

type fakeMemories struct {
	domain.MemoryRepository
	failFor string
	log     *[]string
}

func (f *fakeMemories) DeleteAllByUser(ctx context.Context, id string) error {
	if id == f.failFor {
		return errors.New("qdrant is down")
	}
	*f.log = append(*f.log, "memories:"+id)
	return nil
}

func setup(failFor string, deletedAt map[string]time.Time) (*Purger, *fakeUsers, *[]string) {
	log := &[]string{}
	users := &fakeUsers{deletedAt: deletedAt, log: log}
	return NewPurger(users, &fakeMemories{failFor: failFor, log: log}, 30*24*time.Hour), users, log
}

func TestPurgeDue_DeletesMemoriesBeforeTheUserAndOnlyWhenDue(t *testing.T) {
	now := time.Now()
	day := 24 * time.Hour
	p, users, log := setup("", map[string]time.Time{
		"old":    now.Add(-31 * day),
		"recent": now.Add(-29 * day),
	})

	n, err := p.PurgeDue(context.Background(), now)
	if err != nil || n != 1 {
		t.Fatalf("got n=%d err=%v, want 1 and no error", n, err)
	}
	if want := []string{"memories:old", "user:old"}; !slices.Equal(*log, want) {
		t.Fatalf("calls = %v, want %v (memories must go first)", *log, want)
	}
	if _, ok := users.deletedAt["recent"]; !ok {
		t.Fatal("an account still inside the retention period must be kept")
	}
}

// Qdrant lỗi: giữ tài khoản để lần sau thử lại, không để lại trí nhớ mồ côi; tài khoản khác vẫn được xóa.
func TestPurgeDue_KeepsTheAccountWhenMemoriesCannotBeDeleted(t *testing.T) {
	now := time.Now()
	p, users, log := setup("a", map[string]time.Time{
		"a": now.Add(-40 * 24 * time.Hour),
		"b": now.Add(-40 * 24 * time.Hour),
	})

	n, err := p.PurgeDue(context.Background(), now)
	if err == nil {
		t.Fatal("the failure must be reported")
	}
	if n != 1 {
		t.Fatalf("got %d purged, want 1", n)
	}
	if _, ok := users.deletedAt["a"]; !ok || slices.Contains(*log, "user:a") {
		t.Fatalf("account a must not be hard deleted, calls = %v", *log)
	}
}
