#!/usr/bin/env bash

set -Eeuo pipefail
umask 077

readonly ROOT="${FRAMEY_ROOT:-/home/ec2-user/Framey-Server}"

readonly STATE="$ROOT/.git/framey-dev-success"
readonly DIRTY_STATE="$ROOT/.git/framey-dev-deployment-dirty"
readonly PENDING_FILE="$ROOT/.git/framey-dev-rollback-pending"
readonly LOCK_FILE="$ROOT/.git/framey-dev.lock"

readonly DEPLOY_SCRIPT="$ROOT/framey-infrastructure/scripts/deployment/deploy-dev.sh"

readonly COMPOSE_RELATIVE="framey-infrastructure/docker/dev/docker-compose-dev.yml"
readonly LEGACY_COMPOSE_RELATIVE="framey-infrastructure/docker/dev/docker-compose.dev.yaml"

readonly PREVIOUS_STATE_DIR="$ROOT/.git/framey-dev-previous"
readonly PREVIOUS_COMPOSE_FILE="$ROOT/framey-infrastructure/docker/dev/.docker-compose-previous.yml"

readonly NGINX_CONTAINER="framey-dev-nginx"
readonly NGINX_CONFIG_PATH="/etc/nginx/conf.d/default.conf"

readonly LOCK_TIMEOUT=1200
readonly TARGET="${1:?Usage: deploy-dispatch.sh <deployment-sha>}"

BASE=''

phase() {
    printf '\n========== %s ==========\n' "$1"
}

info() {
    printf '%s\n' "$*"
}

warn() {
    printf '%s\n' "$*" >&2
}

error() {
    printf '%s\n' "$*" >&2
}

file_sha256() {
    if command -v sha256sum >/dev/null 2>&1; then
        sha256sum "$1" | cut -d' ' -f1
    else
        shasum -a 256 "$1" | cut -d' ' -f1
    fi
}

validate_target() {
    phase "Validate Deployment Target"

    if [[ ! "$TARGET" =~ ^[0-9a-f]{40}$ ]]; then
        error "Invalid deployment SHA: $TARGET"
        exit 1
    fi

    info "Deployment target: $TARGET"
}

acquire_deployment_lock() {
    phase "Acquire Deployment Lock"

    echo "배포 Lock 획득 대기"

    exec 9>>"$LOCK_FILE"

    if ! flock -w "$LOCK_TIMEOUT" 9; then
        error "배포 Lock 획득 시간 초과: ${LOCK_TIMEOUT}s"
        exit 1
    fi

    echo "✅ 배포 Lock 획득 완료"
}

fetch_remote() {
    phase "Fetch Remote Repository"

    echo "origin/dev 최신 변경 사항 조회"

    git fetch origin \
        +refs/heads/dev:refs/remotes/origin/dev

    if [[ $(git rev-parse --is-shallow-repository) == true ]]; then
        info "전체 Git 이력 조회"

        git fetch --unshallow origin
    fi
}

validate_commit() {
    phase "Validate Deployment Commit"

    if ! git cat-file -e "$TARGET^{commit}" 2>/dev/null; then
        error "Deployment commit not found: $TARGET"
        exit 1
    fi

    if ! git merge-base --is-ancestor "$TARGET" origin/dev; then
        error "배포 대상이 origin/dev의 커밋 이력에 존재하지 않습니다."
        exit 1
    fi

    echo "✅ 배포 대상 커밋 검증 완료"
}

check_deployment_history() {
    phase "Check Deployment History"

    if [[ -f "$STATE" ]]; then
        BASE=$(cat "$STATE")
    fi

    if [[ ! "$BASE" =~ ^[0-9a-f]{40}$ ]] ||
       ! git cat-file -e "$BASE^{commit}" 2>/dev/null; then

        BASE=''

        warn "유효한 이전 배포 이력이 없습니다."
        return
    fi

    echo "Last successful deployment: $BASE"

    if [[ "$TARGET" != "$BASE" ]] &&
       git merge-base --is-ancestor "$TARGET" "$BASE"; then

        echo "최신 커밋이 이미 배포되어 배포를 건너뜁니다."

        echo "Target SHA: $TARGET"
        echo "Last successful SHA: $BASE"

        if [[ -f "$DIRTY_STATE" || -f "$PENDING_FILE" ]]; then
            warn "복구가 필요한 상태입니다. 최신 커밋으로 재배포하세요."
            exit 1
        fi

        exit 0
    fi

    if [[ -f "$DIRTY_STATE" || -f "$PENDING_FILE" ]]; then
        warn "이전 배포 복구 상태 확인: 전체 배포 필요"
    fi
}

validate_working_tree() {
    phase "Validate Working Tree"

    if [[ -n $(git status --porcelain --untracked-files=no) ]]; then
        error "Tracked changes detected. Aborting deployment."
        exit 1
    fi

    echo "✅ Working Tree 검증 완료"
}

capture_previous_state() {
    phase "Capture Previous Deployment State"

    unset PREVIOUS_COMPOSE
    unset PREVIOUS_NGINX_CONF
    unset PREVIOUS_DEPLOYMENT_SHA

    rm -rf "$PREVIOUS_STATE_DIR"
    rm -f "$PREVIOUS_COMPOSE_FILE"

    if [[ -z "$BASE" ]]; then
        warn "이전 성공 배포가 없어 상태 확보를 생략합니다."
        return
    fi

    if [[ -f "$DIRTY_STATE" || -f "$PENDING_FILE" ]]; then
        warn "이전 배포 상태가 불완전하여 신규 롤백 기준을 생성하지 않습니다."
        return
    fi

    local previous_head
    previous_head=$(git rev-parse HEAD)

    if [[ "$previous_head" != "$BASE" ]]; then
        warn "현재 HEAD와 마지막 성공 SHA가 일치하지 않습니다."
        warn "이전 실행 상태를 신뢰할 수 없어 스냅샷 기준 확보를 생략합니다."
        return
    fi

    mkdir -p "$PREVIOUS_STATE_DIR"

    local compose_path=''
    local candidate

    for candidate in "$COMPOSE_RELATIVE" "$LEGACY_COMPOSE_RELATIVE"; do
        if git cat-file -e "$BASE:$candidate" 2>/dev/null; then
            compose_path="$candidate"
            break
        fi
    done

    if [[ -z "$compose_path" ]]; then
        warn "이전 Compose 설정을 찾지 못했습니다."
        return
    fi

    git show "$BASE:$compose_path" >"$PREVIOUS_COMPOSE_FILE"

    export PREVIOUS_COMPOSE="$PREVIOUS_COMPOSE_FILE"
    export PREVIOUS_DEPLOYMENT_SHA="$BASE"

    echo "Previous Compose: ${BASE:0:12} ($compose_path)"

    if docker container inspect "$NGINX_CONTAINER" >/dev/null 2>&1 &&
       docker cp \
           "$NGINX_CONTAINER:$NGINX_CONFIG_PATH" \
           "$PREVIOUS_STATE_DIR/default.conf" >/dev/null 2>&1; then

        export PREVIOUS_NGINX_CONF="$PREVIOUS_STATE_DIR/default.conf"

        echo "✅ 이전 Nginx 설정 확보 완료"
    else
        warn "이전 Nginx 설정을 확보하지 못했습니다."
    fi
}

checkout_target() {
    phase "Checkout Deployment Commit"

    git checkout --detach "$TARGET"

    echo "✅ Checkout 완료: $TARGET"
}

execute_deployment() {
    phase "Execute DEV Deployment"

    if [[ ! -f "$DEPLOY_SCRIPT" ]]; then
        error "Deployment script not found: $DEPLOY_SCRIPT"
        exit 1
    fi

    export FRAMEY_DISPATCHER_SHA256
    FRAMEY_DISPATCHER_SHA256=$(file_sha256 "${BASH_SOURCE[0]}")

    echo "DEV 배포 스크립트 실행"

    exec bash "$DEPLOY_SCRIPT" "$TARGET"
}

main() {
    validate_target

    cd "$ROOT"

    acquire_deployment_lock
    fetch_remote
    validate_commit
    check_deployment_history
    validate_working_tree
    capture_previous_state
    checkout_target
    execute_deployment
}

main
