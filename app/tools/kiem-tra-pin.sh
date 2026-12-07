#!/usr/bin/env bash
# Mục 16: chạy TRƯỚC khi bật ghim chứng chỉ trong network_security_config.xml (và định kỳ sau đó).
# Kiểm tra chuỗi chứng chỉ server đang gửi có đi lên một root đã ghim (ISRG Root X1, X2, YR hoặc YE) hay không.
# Cách chạy:  bash app/tools/kiem-tra-pin.sh [tên-miền]
set -euo pipefail
host="${1:-todo.phongngohong.online}"

out=$(echo | timeout 30 openssl s_client -connect "$host:443" -servername "$host" -showcerts 2>/dev/null || true)
if ! grep -q 'BEGIN CERTIFICATE' <<<"$out"; then
    echo "KHÔNG KẾT NỐI ĐƯỢC $host:443 — chưa kiểm tra được, đừng bật ghim."
    exit 2
fi

echo "Chuỗi chứng chỉ của $host:"
grep -E '^ *([0-9]+ s:|i:)' <<<"$out" | sed 's/^/  /'
top_issuer=$(grep -E '^ *i:' <<<"$out" | tail -1)

if grep -qE 'CN ?= ?(ISRG Root X[12]|Root Y[RE])( |$|,)' <<<"$top_issuer"; then
    echo "ĐẠT: chuỗi đi lên một root của ISRG đã ghim."
else
    echo "KHÔNG ĐẠT: chuỗi không đi lên root nào đã ghim. Bật ghim sẽ làm app mất kết nối."
    exit 1
fi
