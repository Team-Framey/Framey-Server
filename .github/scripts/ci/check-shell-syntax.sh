#!/usr/bin/env bash

set -euo pipefail

SECONDS=0

fail() {
    echo "$* (${SECONDS}초)" >&2
    exit 1
}

abort() {
    echo "$* (${SECONDS}초)" >&2
    exit 1
}

ROOT_DIR="$(git rev-parse --show-toplevel)" \
    || abort "Git 저장소 경로를 확인할 수 없습니다."

cd "$ROOT_DIR" \
    || abort "Git 저장소로 이동할 수 없습니다."

echo "Shell 스크립트 문법 검증"

SCRIPT_DIRS=(
    ".github/scripts"
    "framey-infrastructure/scripts"
    ".githooks"
)

echo "[1] 검증 대상 디렉터리 확인"

for dir in "${SCRIPT_DIRS[@]}"; do
    [[ -d "$dir" ]] \
        || abort "검증 대상 디렉터리가 없습니다: $dir"
done

echo "검증 대상 디렉터리 확인 완료"

SCRIPT_LIST="$(mktemp)" \
    || abort "스크립트 목록을 저장할 임시 파일 생성 실패"

trap 'rm -f "$SCRIPT_LIST"' EXIT

echo "[2] 검증 대상 스크립트 탐색"

find "${SCRIPT_DIRS[@]}" \
    -type f \
    \( \
        -name '*.sh' \
        -o -name 'pre-commit' \
        -o -name 'pre-push' \
    \) \
    -print0 > "$SCRIPT_LIST" \
    || abort "Shell 스크립트 탐색 실패"

[[ -s "$SCRIPT_LIST" ]] \
    || abort "검증할 Shell 스크립트가 없습니다."

echo "검증 대상 스크립트 탐색 완료"

CHECK_COUNT=0
FAIL_COUNT=0

echo "[3] Shell 스크립트 문법 검증"

while IFS= read -r -d '' script; do

    echo "➡️ 검증 중: $script"

    CHECK_COUNT=$((CHECK_COUNT + 1))

    if bash -n "$script"; then
        echo "✅ 문법 검증 완료: $script"
    else
        echo "문법 오류: $script" >&2
        FAIL_COUNT=$((FAIL_COUNT + 1))
    fi

done < "$SCRIPT_LIST"

echo ""
echo "Shell 스크립트 검증 결과"

echo "검증 대상: ${CHECK_COUNT}개"
echo "검증 성공: $((CHECK_COUNT - FAIL_COUNT))개"

if ((FAIL_COUNT > 0)); then
    echo "🔴 검증 실패: ${FAIL_COUNT}개" >&2
    fail "Shell 스크립트 문법 검증 실패"
fi

echo "Shell 스크립트 문법 검증 완료 (${SECONDS}초)"

exit 0
