-- Khóa tài khoản tạm thời sau nhiều lần đăng nhập sai (mục 1 trong docs/DE-XUAT-BAO-MAT.md).
-- failed_login_attempts: số lần sai liên tiếp hiện tại (về 0 khi đăng nhập đúng hoặc khi bắt đầu khóa).
-- locked_until: tới thời điểm này tài khoản bị từ chối đăng nhập.
ALTER TABLE users
    ADD COLUMN IF NOT EXISTS failed_login_attempts INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS locked_until TIMESTAMP WITH TIME ZONE;
