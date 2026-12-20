#!/usr/bin/env bash
readonly DEPLOY_LOCK_FD=9
readonly DEPLOY_LOCK_TIMEOUT="${DEPLOY_LOCK_TIMEOUT:-1200}"

ensure_deployment_lock() {
    local root=$1
    local lock="$root/.git/framey-dev.lock"
    local lib_dir

    lib_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

    if python3 "$lib_dir/deployment_lock.py" check "$lock" 2>/dev/null; then
        printf '[INFO] 상위 프로세스가 점유한 배포 Lock을 재사용합니다.\n'
        return 0
    fi

    if ! command -v flock >/dev/null 2>&1; then
        printf '[ERROR] flock 명령이 필요합니다.\n' >&2
        return 1
    fi

    exec 9>"$lock"

    printf '[INFO] 배포 Lock 대기 (최대 %ss)\n' "$DEPLOY_LOCK_TIMEOUT"

    if ! flock -w "$DEPLOY_LOCK_TIMEOUT" 9; then
        printf '[ERROR] 배포 Lock 획득 시간 초과\n' >&2
        return 1
    fi

    printf '[INFO] 배포 Lock 획득\n'
}
