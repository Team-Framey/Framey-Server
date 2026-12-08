#!/usr/bin/env bash
# FRAMEY DEV 배포 진입점

set -Eeuo pipefail

ROOT=/home/ec2-user/Framey-Server
STATE="$ROOT/.git/framey-dev-success"

TARGET=${1:?Deployment SHA required}

[[ "$TARGET" =~ ^[0-9a-f]{40}$ ]] || {
    echo "ERROR: Invalid deployment SHA: $TARGET" >&2
    exit 1
}

cd "$ROOT"

echo "🔒 동시 배포 방지 Lock 확인"

exec 9>"$ROOT/.git/framey-dev.lock"

if ! flock -w 1200 9; then
    echo "ERROR: Deployment lock timeout" >&2
    exit 1
fi

echo "☑️ Deployment Lock acquired"
echo "🔄 Fetching origin/dev"

git fetch origin \
    +refs/heads/dev:refs/remotes/origin/dev

if [[ $(git rev-parse --is-shallow-repository) == true ]]; then
    git fetch --unshallow origin
fi

echo "✅ 배포 대상 커밋 검증: $TARGET"
if ! git cat-file -e "$TARGET^{commit}" 2>/dev/null; then
    echo "ERROR: Deployment commit not found: $TARGET" >&2
    exit 1
fi

if ! git merge-base --is-ancestor "$TARGET" origin/dev; then
    echo "ERROR: Deployment commit is not an ancestor of origin/dev: $TARGET" >&2
    exit 1
fi

if [[ -f "$STATE" ]]; then
    BASE=$(cat "$STATE")

    if git cat-file -e "$BASE^{commit}" 2>/dev/null; then

        if [[ "$TARGET" != "$BASE" ]] && \
           git merge-base --is-ancestor "$TARGET" "$BASE"; then

            echo "⏭️ 최신 커밋이 이미 배포되어 있어 배포를 건너뜁니다."
            echo "Target SHA: $TARGET"
            echo "Last successful SHA: $BASE"

            exit 0
        fi

    fi
fi

echo "✅ 작업 디렉터리 상태 확인"
if [[ -n $(git status --porcelain --untracked-files=no) ]]; then
    echo "ERROR: Tracked changes detected. Aborting deployment." >&2
    exit 1
fi

echo "🔄 Checkout: $TARGET"
git checkout --detach "$TARGET"

echo "🚀 DEV 배포 스크립트 실행"
exec "$ROOT/framey-infrastructure/scripts/deploy-dev.sh" "$TARGET"
