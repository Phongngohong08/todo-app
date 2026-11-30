package router

import (
	"encoding/json"
	"net"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"testing"
	"todo-backend/internal/infrastructure/qdrant"
)

// fakeQdrant giả lập endpoint xóa điểm của Qdrant: xóa theo danh sách id ("points")
// hoặc theo bộ lọc "must" gồm has_id và match payload user_id. Điều kiện lạ làm test thất bại.
type fakeQdrant struct {
	mu     sync.Mutex
	owners map[string]string // id trí nhớ -> user_id
}

type fakeCondition struct {
	HasID []string `json:"has_id"`
	Key   string   `json:"key"`
	Match *struct {
		Value string `json:"value"`
	} `json:"match"`
}

func (f *fakeQdrant) handler(t *testing.T) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodPost || !strings.HasSuffix(r.URL.Path, "/points/delete") {
			t.Errorf("unexpected qdrant call: %s %s", r.Method, r.URL.Path)
			w.WriteHeader(http.StatusNotFound)
			return
		}
		var body struct {
			Points []string `json:"points"`
			Filter *struct {
				Must []fakeCondition `json:"must"`
			} `json:"filter"`
		}
		if err := json.NewDecoder(r.Body).Decode(&body); err != nil {
			t.Errorf("decode qdrant body: %v", err)
		}

		f.mu.Lock()
		defer f.mu.Unlock()
		for _, id := range body.Points {
			delete(f.owners, id)
		}
		if body.Filter != nil {
			if len(body.Filter.Must) == 0 {
				t.Error("empty delete filter would remove every point")
				return
			}
			for id, owner := range f.owners {
				matched := true
				for _, c := range body.Filter.Must {
					switch {
					case len(c.HasID) > 0:
						matched = matched && contains(c.HasID, id)
					case c.Key == "user_id" && c.Match != nil:
						matched = matched && c.Match.Value == owner
					default:
						t.Errorf("unsupported filter condition: %+v", c)
						matched = false
					}
				}
				if matched {
					delete(f.owners, id)
				}
			}
		}
		w.Write([]byte(`{"status":"ok"}`))
	}
}

func contains(list []string, want string) bool {
	for _, v := range list {
		if v == want {
			return true
		}
	}
	return false
}

func (f *fakeQdrant) has(id string) bool {
	f.mu.Lock()
	defer f.mu.Unlock()
	_, ok := f.owners[id]
	return ok
}

const (
	ownMemoryID   = "11111111-1111-4111-8111-111111111111"
	otherMemoryID = "22222222-2222-4222-8222-222222222222"
)

// newMemoryTestServer dựng router với QdrantClient thật trỏ vào fakeQdrant. Có hai trí nhớ:
// một của người dùng đang đăng nhập, một của người khác.
func newMemoryTestServer(t *testing.T) (*testServer, *fakeQdrant) {
	t.Helper()
	fake := &fakeQdrant{owners: map[string]string{otherMemoryID: "another-user"}}
	srv := httptest.NewServer(fake.handler(t))
	t.Cleanup(srv.Close)

	host, port, err := net.SplitHostPort(srv.Listener.Addr().String())
	if err != nil {
		t.Fatal(err)
	}
	s := newTestServer(t, Options{}, func(d *Dependencies) {
		d.MemoryRepo = qdrant.NewQdrantClient(host, port)
	})
	for id := range s.users.users {
		fake.owners[ownMemoryID] = id
	}
	return s, fake
}

func TestDeleteMemory_CannotDeleteAnotherUsersMemory(t *testing.T) {
	s, fake := newMemoryTestServer(t)

	w := s.do(http.MethodDelete, "/api/v1/ai/memories/"+otherMemoryID, nil, s.authed())

	// Trả thành công như khi xóa id không tồn tại, để không lộ id đó có thật hay không.
	if w.Code != http.StatusOK {
		t.Fatalf("got %d, want 200", w.Code)
	}
	if !fake.has(otherMemoryID) {
		t.Fatal("memory owned by another user was deleted")
	}
	if !fake.has(ownMemoryID) {
		t.Fatal("unrelated memory was deleted")
	}
}

func TestDeleteMemory_DeletesOnlyTheRequestedOwnMemory(t *testing.T) {
	s, fake := newMemoryTestServer(t)

	w := s.do(http.MethodDelete, "/api/v1/ai/memories/"+ownMemoryID, nil, s.authed())

	if w.Code != http.StatusOK {
		t.Fatalf("got %d, want 200", w.Code)
	}
	if fake.has(ownMemoryID) {
		t.Fatal("own memory should have been deleted")
	}
	if !fake.has(otherMemoryID) {
		t.Fatal("unrelated memory was deleted")
	}
}
