-- Xóa tài khoản (mục 11 trong docs/DE-XUAT-BAO-MAT.md): đánh dấu trước, xóa hẳn sau thời gian chờ.
ALTER TABLE users ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP WITH TIME ZONE;
CREATE INDEX IF NOT EXISTS idx_users_deleted_at ON users (deleted_at) WHERE deleted_at IS NOT NULL;
