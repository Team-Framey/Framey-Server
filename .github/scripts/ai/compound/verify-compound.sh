#!/usr/bin/env bash

set -Eeuo pipefail
umask 077

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

readonly SCRIPT_DIR

echo "Compound Engineering 검증 환경 확인"

[[ -f "$SCRIPT_DIR/verify-compound.py" ]] || {
    echo "Compound 검증 스크립트가 없습니다." >&2
    exit 1
}

exec /usr/bin/python3 -I "$SCRIPT_DIR/verify-compound.py"
