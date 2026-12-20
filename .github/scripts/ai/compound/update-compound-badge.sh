#!/usr/bin/env bash

set -Eeuo pipefail
umask 077

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

readonly SCRIPT_DIR

echo "Compound Engineering 배지 갱신 환경 확인"

[[ -f "$SCRIPT_DIR/update-compound-badge.py" ]] || {
    echo "배지 갱신 스크립트가 없습니다." >&2
    exit 1
}

exec /usr/bin/python3 -I "$SCRIPT_DIR/update-compound-badge.py"
