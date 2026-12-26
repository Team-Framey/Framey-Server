#!/usr/bin/env bash

set -Eeuo pipefail
umask 077

readonly ROOT="${FRAMEY_ROOT:-/home/ec2-user/Framey-Server}"
readonly TARGET="${1:?Deployment SHA required}"

cd "$ROOT"

export FRAMEY_IMAGE_TAG="$TARGET"

readonly STATE="$ROOT/.git/framey-dev-success"
readonly DIRTY_STATE="$ROOT/.git/framey-dev-deployment-dirty"
readonly ROLLBACK_ROOT="$ROOT/.git/framey-dev-rollbacks"
readonly ROLLBACK_PENDING="$ROOT/.git/framey-dev-rollback-pending"
readonly LOG_ROOT="$ROOT/.git/framey-dev-logs"

readonly SCRIPT_ROOT="$ROOT/framey-infrastructure/scripts"
readonly DEPLOYMENT_DIR="$SCRIPT_ROOT/deployment"
readonly ROLLBACK_DIR="$SCRIPT_ROOT/rollback"
readonly MAINTENANCE_DIR="$SCRIPT_ROOT/maintenance"
readonly VERIFICATION_DIR="$SCRIPT_ROOT/verification"

readonly SNAPSHOT_SCRIPT="$ROLLBACK_DIR/snapshot-dev.py"
readonly ROLLBACK_SCRIPT="$ROLLBACK_DIR/rollback-dev.sh"
readonly PRUNE_SCRIPT="$MAINTENANCE_DIR/prune-dev-rollbacks.py"
readonly PRUNE_LOGS_SCRIPT="$MAINTENANCE_DIR/prune-deploy-logs.py"
readonly VERIFY_RUNTIME_SCRIPT="$VERIFICATION_DIR/verify-runtime.py"

source "$SCRIPT_ROOT/lib/deployment-lock.sh"
source "$SCRIPT_ROOT/lib/https-auth.sh"

readonly COMPOSE="framey-infrastructure/docker/dev/docker-compose-dev.yml"
readonly RABBITMQ_COMPOSE="framey-infrastructure/docker/dev/docker-compose-rabbitmq.yml"

readonly REDIS_COMPOSE="framey-infrastructure/docker/dev/docker-compose-redis.yml"

readonly NETWORK="framey-dev"
readonly RABBITMQ_CONTAINER="framey-dev-rabbitmq"
readonly REDIS_CONTAINER="framey-dev-redis"
readonly BASE_URL="https://dev-swagger.framey.kr"

readonly HEALTH_ATTEMPTS=40
readonly HEALTH_INTERVAL=5
readonly HEALTH_TIMEOUT=5

SERVICES=()
APP_SERVICES=()
BUILD=()
APPS=()
VERIFY_APPS=()
UNMAPPED=()

MEMBER=false
COLLAGE=false
ARCHIVE=false
SWAGGER=false
NGINX=false
RABBITMQ=false
REDIS=false

FULL=false
BASE=''
SNAPSHOT=''
DEPLOY_MUTATED=false
FAILED_CONTAINER=''

DEPLOY_STARTED=$SECONDS
DEPLOY_SINCE=$(date -u '+%Y-%m-%dT%H:%M:%SZ')

PHASE='초기화'
PHASE_STARTED=$SECONDS

if [[ ! "$TARGET" =~ ^[0-9a-f]{40}$ ]]; then
    echo "Invalid deployment SHA: $TARGET" >&2
    exit 1
fi

mkdir -p "$LOG_ROOT"
chmod 700 "$LOG_ROOT"

readonly LOG_DIR="$LOG_ROOT/$(date -u '+%Y%m%dT%H%M%SZ')-${TARGET:0:12}-$$"

mkdir -p "$LOG_DIR"
chmod 700 "$LOG_DIR"

log() {
    printf '[%s] [%s] %s\n' \
        "$(date -u '+%H:%M:%S UTC')" \
        "$PHASE" \
        "$*"
}

phase() {
    log "완료 ($((SECONDS - PHASE_STARTED))s)"

    PHASE=$1
    PHASE_STARTED=$SECONDS
    FAILED_CONTAINER=''

    printf '\n'

    log "➡️ 시작"
}

warn() {
    log "🟠 $*" >&2
}

error() {
    log "$*" >&2
}

run_logged() {
    local name=$1
    shift

    local file="$LOG_DIR/$name.log"
    local started=$SECONDS
    local code

    log "$name 실행 중"

    if "$@" >"$file" 2>&1; then
        log "$name 성공 ($((SECONDS - started))s)"
    else
        code=$?

        error "$name 실패: exit=$code"

        tail -n 120 "$file" >&2 || true

        error "전체 출력: $file"

        return "$code"
    fi
}

finalize_logs() {
    local code=$?
    local result=failed

    if ((code == 0)); then
        result=success
    fi

    if [[ -d "$LOG_DIR" ]]; then
        printf '%s\n' "$result" >"$LOG_DIR/result" || true
    fi

    if command -v python3 >/dev/null 2>&1; then
        python3 "$PRUNE_LOGS_SCRIPT" \
            --root "$LOG_ROOT" \
            --protect "$LOG_DIR" \
            --success-days "${LOG_SUCCESS_RETENTION_DAYS:-7}" \
            --failure-days "${LOG_FAILURE_RETENTION_DAYS:-30}" \
            --max-success "${LOG_SUCCESS_MAX_COUNT:-20}" \
            --max-failure "${LOG_FAILURE_MAX_COUNT:-50}" \
            --legacy-root "${TMPDIR:-/tmp}" \
            >/dev/null 2>&1 || true
    fi

    return "$code"
}

trap finalize_logs EXIT

compose() {
    docker compose -f "$COMPOSE" "$@"
}

rabbitmq_compose() {
    docker compose -f "$RABBITMQ_COMPOSE" "$@"
}

redis_compose() {
    docker compose -f "$REDIS_COMPOSE" "$@"
}

running() {
    [[ $(docker inspect -f '{{.State.Running}}' "$1" 2>/dev/null) == true ]]
}

mark_deployment_dirty() {
    if [[ "$DEPLOY_MUTATED" == true ]]; then
        return
    fi

    printf '%s\n' "$TARGET" >"$DIRTY_STATE.tmp"
    mv "$DIRTY_STATE.tmp" "$DIRTY_STATE"

    DEPLOY_MUTATED=true

    log "컨테이너 변경 상태 기록 완료"
}

check_app_health() {
    local app=$1
    local port
    local attempt
    local response=''
    local status='request_failed'
    local started=$SECONDS

    FAILED_CONTAINER="framey-dev-$app"

    case "$app" in
        member) port=8081 ;;
        collage) port=8082 ;;
        archive) port=8083 ;;
        *)
            error "알 수 없는 애플리케이션: $app"
            return 1
            ;;
    esac

    log "$app 헬스체크 시작"

    for ((attempt = 1; attempt <= HEALTH_ATTEMPTS; attempt++)); do
        if response=$(docker exec "framey-dev-$app" \
            wget -T "$HEALTH_TIMEOUT" -qO- \
            "http://127.0.0.1:$port/actuator/health" \
            2>"$LOG_DIR/health-$app.stderr"); then

            if status=$(printf '%s' "$response" | python3 -c '
import json
import sys

try:
    document = json.load(sys.stdin)
except (ValueError, UnicodeError):
    print("invalid_json")
    sys.exit(1)

status = document.get("status") if isinstance(document, dict) else None

print(status if isinstance(status, str) else "missing_status")
sys.exit(0 if status == "UP" else 1)
'); then
                log "$app 정상 ($((SECONDS - started))s, attempt=$attempt)"

                FAILED_CONTAINER=''

                return 0
            fi
        else
            status='request_failed'
        fi

        if ((attempt == 1 || attempt % 5 == 0)); then
            log "$app 대기: status=$status, attempt=$attempt/$HEALTH_ATTEMPTS"
        fi

        if ((attempt < HEALTH_ATTEMPTS)); then
            sleep "$HEALTH_INTERVAL"
        fi
    done

    printf '%s' "$response" >"$LOG_DIR/health-$app.body"

    error "$app 헬스체크 실패: status=$status"

    tail -n 10 "$LOG_DIR/health-$app.stderr" >&2 || true

    return 1
}

check_rabbitmq_health() {
    local attempt
    local status

    FAILED_CONTAINER="$RABBITMQ_CONTAINER"

    log "RabbitMQ 헬스체크 시작"

    for ((attempt = 1; attempt <= HEALTH_ATTEMPTS; attempt++)); do
        status=$(docker inspect \
            -f '{{.State.Health.Status}}' \
            "$RABBITMQ_CONTAINER" 2>/dev/null || echo missing)

        if [[ "$status" == healthy ]]; then
            log "RabbitMQ 정상"

            FAILED_CONTAINER=''

            return 0
        fi

        if ((attempt == 1 || attempt % 5 == 0)); then
            log "RabbitMQ 대기: status=$status, attempt=$attempt/$HEALTH_ATTEMPTS"
        fi

        if ((attempt < HEALTH_ATTEMPTS)); then
            sleep "$HEALTH_INTERVAL"
        fi
    done

    error "RabbitMQ 헬스체크 실패"

    return 1
}

check_rabbitmq_credentials() {
    FAILED_CONTAINER="$RABBITMQ_CONTAINER"

    log "RabbitMQ 계정 검증"

    if ! docker exec "$RABBITMQ_CONTAINER" \
        rabbitmqctl authenticate_user \
        "$DEV_RABBITMQ_USER" \
        "$DEV_RABBITMQ_PASSWORD" >/dev/null 2>&1; then

        error "RabbitMQ 인증 실패: 기존 볼륨의 계정 정보를 확인하세요."

        return 1
    fi

    log "RabbitMQ 계정 검증 완료"

    FAILED_CONTAINER=''
}

check_redis_health() {
    local attempt
    local status

    FAILED_CONTAINER="$REDIS_CONTAINER"

    log "Redis 헬스체크 시작"

    for ((attempt = 1; attempt <= HEALTH_ATTEMPTS; attempt++)); do
        status=$(docker inspect \
            -f '{{.State.Health.Status}}' \
            "$REDIS_CONTAINER" 2>/dev/null || echo missing)

        if [[ "$status" == healthy ]]; then
            log "Redis 정상"

            FAILED_CONTAINER=''

            return 0
        fi

        if ((attempt == 1 || attempt % 5 == 0)); then
            log "Redis 대기: status=$status, attempt=$attempt/$HEALTH_ATTEMPTS"
        fi

        if ((attempt < HEALTH_ATTEMPTS)); then
            sleep "$HEALTH_INTERVAL"
        fi
    done

    error "Redis 헬스체크 실패"

    return 1
}

check_redis_credentials() {
    FAILED_CONTAINER="$REDIS_CONTAINER"

    log "Redis 계정 검증"

    if ! docker exec -e "REDISCLI_AUTH=$DEV_REDIS_PASSWORD" "$REDIS_CONTAINER" \
        sh -c 'redis-cli ping | grep -q PONG' >/dev/null 2>&1; then

        error "Redis 인증 실패: DEV_REDIS_PASSWORD 를 확인하세요."

        return 1
    fi

    log "Redis 계정 검증 완료"

    FAILED_CONTAINER=''
}

snapshot_is_complete() {
    [[ -n "$SNAPSHOT" && -f "$SNAPSHOT/manifest.json" ]] || return 1

    python3 - "$SNAPSHOT/manifest.json" <<'PY'
import json
import sys

with open(sys.argv[1], encoding="utf-8") as source:
    manifest = json.load(source)

valid = (
    manifest.get("composeSource") == "previous"
    and manifest.get("complete") is True
    and manifest.get("missing") == []
    and bool(manifest.get("images"))
)

sys.exit(0 if valid else 1)
PY
}

failed() {
    local code=$1
    local line=$2

    if ((BASH_SUBSHELL > 0)); then
        exit "$code"
    fi

    trap - ERR
    set +e

    printf '\n'

    error "배포 실패: exit=$code, line=$line"
    error "BASE=${BASE:-none}"
    error "TARGET=$TARGET"
    error "실패 대상: ${FAILED_CONTAINER:-미지정}"
    error "상세 로그: $LOG_DIR"

    compose ps -a >&2

    if [[ -n "$FAILED_CONTAINER" ]]; then
        docker inspect --format \
            'status={{.State.Status}} exit={{.State.ExitCode}} oom={{.State.OOMKilled}} restarts={{.RestartCount}}{{if .State.Health}} health={{.State.Health.Status}}{{end}}' \
            "$FAILED_CONTAINER" >&2

        docker logs \
            --since "$DEPLOY_SINCE" \
            --tail 100 \
            --timestamps \
            "$FAILED_CONTAINER" >&2
    fi

    if [[ "$DEPLOY_MUTATED" == true ]]; then
        warn "일부 컨테이너가 변경되었을 수 있습니다."
        warn "다음 배포는 전체 배포로 진행합니다."

        if [[ "${AUTO_ROLLBACK:-false}" == true ]]; then
            if [[ "${ROLLBACK_SCHEMA_COMPATIBLE:-false}" != true ]]; then
                warn "자동 롤백 생략: DB 스키마 호환성 승인 없음"

            elif ! snapshot_is_complete; then
                warn "자동 롤백 생략: 유효한 전체 스냅샷 없음"

            elif FRAMEY_ROOT="$ROOT" \
                bash "$ROLLBACK_SCRIPT" "$SNAPSHOT"; then

                log "이전 컨테이너 복구 완료"
                log "원래 배포 결과는 실패로 유지합니다."

            else
                error "롤백 실패: 수동 복구가 필요합니다."
            fi
        else
            warn "수동 롤백 스냅샷: ${SNAPSHOT:-없음}"
        fi

        warn "RabbitMQ, Redis와 DB 스키마는 롤백 대상이 아닙니다."
    fi

    exit "$code"
}

trap 'failed "$?" "$LINENO"' ERR

validate_dependencies() {
    phase "실행 환경 검증"

    local command

    for command in git docker flock python3; do
        if ! command -v "$command" >/dev/null 2>&1; then
            error "필수 명령어 누락: $command"

            return 1
        fi
    done

    python3 -c '
import sys

if sys.version_info < (3, 10):
    sys.exit("Python 3.10 or later is required")
'

    docker info >/dev/null
    docker compose version >/dev/null
}

acquire_lock() {
    phase "배포 Lock 확인"

    ensure_deployment_lock "$ROOT"
}

validate_target() {
    phase "배포 대상 검증"

    local actual_head

    actual_head=$(git rev-parse HEAD)

    if [[ "$actual_head" != "$TARGET" ]]; then
        error "현재 HEAD와 배포 대상 SHA가 일치하지 않습니다."
        error "deploy-dispatch.sh를 통해 실행해 주세요."

        return 1
    fi

    if [[ -f "$STATE" ]]; then
        BASE=$(cat "$STATE")
    fi

    if [[ ! "$BASE" =~ ^[0-9a-f]{40}$ ]] ||
       ! git cat-file -e "$BASE^{commit}" 2>/dev/null; then

        BASE=''
    fi

    log "BASE=${BASE:-none}"
    log "TARGET=$TARGET"
}

file_sha256() {
    if command -v sha256sum >/dev/null 2>&1; then
        sha256sum "$1" | cut -d' ' -f1
    else
        shasum -a 256 "$1" | cut -d' ' -f1
    fi
}

verify_dispatcher_version() {
    phase "Dispatcher 버전 검증"

    local repo_script="$DEPLOYMENT_DIR/deploy-dispatch.sh"
    local expected
    local actual="${FRAMEY_DISPATCHER_SHA256:-}"

    if [[ ! -f "$repo_script" ]]; then
        warn "저장소 Dispatcher를 찾을 수 없습니다."

        [[ "${DISPATCHER_VERSION_STRICT:-false}" != true ]]

        return
    fi

    expected=$(file_sha256 "$repo_script")

    if [[ "$actual" != "$expected" ]]; then
        warn "서버 Dispatcher와 저장소 버전이 일치하지 않습니다."
        warn "Server: ${actual:-unknown}"
        warn "Repository: $expected"

        log "sudo install -m 755 $repo_script /opt/framey/bin/deploy-dispatch.sh"

        [[ "${DISPATCHER_VERSION_STRICT:-false}" != true ]]

        return
    fi

    log "Dispatcher 버전 일치: ${actual:0:12}"
}

select_all_services() {
    FULL=true

    MEMBER=true
    COLLAGE=true
    ARCHIVE=true
    SWAGGER=true
    NGINX=true
    RABBITMQ=true
    REDIS=true
}

determine_full_deployment() {
    if [[ -n "$BASE" && "$TARGET" != "$BASE" ]] &&
       git merge-base --is-ancestor "$TARGET" "$BASE"; then

        if [[ -f "$DIRTY_STATE" || -f "$ROLLBACK_PENDING" ]]; then
            error "복구 상태에서 과거 커밋을 배포할 수 없습니다."

            return 1
        fi

        log "최신 커밋이 이미 배포되어 있습니다."

        exit 0
    fi

    if [[ "${FORCE_FULL:-false}" == true ||
          -f "$DIRTY_STATE" ||
          -f "$ROLLBACK_PENDING" ]]; then

        FULL=true

        log "전체 배포 필요 상태 확인"

    elif [[ -z "$BASE" ]]; then
        FULL=true

        log "이전 배포 이력 없음: 전체 배포"

    elif ! git merge-base --is-ancestor "$BASE" "$TARGET"; then
        FULL=true

        log "배포 이력 분기: 전체 배포"
    fi
}

detect_changed_services() {
    phase "배포 계획"

    determine_full_deployment

    if [[ "$FULL" == true ]]; then
        select_all_services

        return
    fi

    local diff_file="$LOG_DIR/changed-files"
    local file

    git diff \
        --name-only \
        --no-renames \
        -z \
        "$BASE" \
        "$TARGET" >"$diff_file"

    while IFS= read -r -d '' file; do
        case "$file" in
            framey-common/checkstyle/*)
                ;;

            framey-common/*|\
            framey-monitoring/*|\
            build.gradle|\
            settings.gradle|\
            gradle.properties|\
            gradle/*|\
            gradlew|\
            gradlew.bat|\
            .dockerignore|\
            .github/scripts/ci/gradle-with-retry.sh)
                MEMBER=true
                COLLAGE=true
                ARCHIVE=true
                ;;

            framey-application/member-service/*)
                MEMBER=true
                ;;

            framey-application/collage-service/*)
                COLLAGE=true
                ;;

            framey-application/archive-service/*)
                ARCHIVE=true
                ;;

            framey-infrastructure/swagger-dev/*)
                SWAGGER=true
                ;;

            framey-infrastructure/nginx/*)
                NGINX=true
                ;;

            framey-infrastructure/docker/dev/docker-compose-rabbitmq.yml)
                RABBITMQ=true
                ;;

            framey-infrastructure/docker/dev/docker-compose-redis.yml)
                REDIS=true
                ;;

            framey-infrastructure/docker/dev/*|\
            .github/workflows/cd-dev.yml)
                MEMBER=true
                COLLAGE=true
                ARCHIVE=true
                SWAGGER=true
                NGINX=true
                ;;

            .github/*|\
            .claude/*|\
            docs/*|\
            guide-docs/*|\
            claude-review-docs/*|\
            CLAUDE.md|\
            COMPOUND_ENGINEERING.md|\
            README.md|\
            .coderabbit.yaml|\
            .editorconfig|\
            .gitattributes|\
            .gitignore|\
            .githooks/*|\
            framey-infrastructure/docker/local/*|\
            framey-infrastructure/docker/test/*|\
            framey-infrastructure/scripts/*|\
            framey-infrastructure/systemd/*|\
            framey-infrastructure/tests/*)
                ;;

            *)
                UNMAPPED+=("$file")
                ;;
        esac
    done <"$diff_file"

    if ((${#UNMAPPED[@]})); then
        warn "배포 규칙에 매핑되지 않은 변경 파일:"

        printf '  - %s\n' "${UNMAPPED[@]}" >&2

        warn "변경 누락 방지를 위해 전체 배포를 진행합니다."

        select_all_services
    fi
}

collect_services() {
    local app
    local selected

    for app in member collage archive; do
        case "$app" in
            member) selected=$MEMBER ;;
            collage) selected=$COLLAGE ;;
            archive) selected=$ARCHIVE ;;
        esac

        if [[ "$selected" == true ]]; then
            SERVICES+=("$app-dev")
            APP_SERVICES+=("$app-dev")
            BUILD+=("$app-dev")
            APPS+=("$app")
        fi
    done

    if [[ "$SWAGGER" == true ]]; then
        SERVICES+=(swagger-dev)
        APP_SERVICES+=(swagger-dev)
        BUILD+=(swagger-dev)
    fi

    if [[ "$NGINX" == true ]]; then
        SERVICES+=(nginx)
    fi

    log "전체 배포: $FULL"
    log "Services: ${SERVICES[*]:-none}"
    log "RabbitMQ: $RABBITMQ"
    log "Redis: $REDIS"
}

require_environment() {
    local name

    for name in "$@"; do
        if [[ -z "${!name:-}" ]]; then
            error "필수 환경변수 누락: $name"

            return 1
        fi
    done
}

validate_environment() {
    phase "배포 환경 검증"

    if [[ "$RABBITMQ" == true ]] || ((${#SERVICES[@]})); then
        require_environment \
            DEV_RABBITMQ_HOST \
            DEV_RABBITMQ_PORT \
            DEV_RABBITMQ_USER \
            DEV_RABBITMQ_PASSWORD

        rabbitmq_compose config --quiet
    fi

    if [[ "$REDIS" == true ]] || ((${#SERVICES[@]})); then
        require_environment DEV_REDIS_PASSWORD

        redis_compose config --quiet
    fi

    if ((${#SERVICES[@]})); then
        require_environment \
            DEV_DB_URL \
            DEV_DB_USER \
            DEV_DB_PASSWORD \
            DEV_INTERNAL_API_SECRET \
            DEV_JWT_PUBLIC_KEY \
            DEV_JWT_PRIVATE_KEY \
            DEV_S3_BUCKET \
            DEV_S3_REGION

        validate_https_credentials

        if [[ ! -s "${DEV_AUTH_FILE:-/etc/framey/dev.htpasswd}" ]]; then
            error "Basic Auth 파일이 없거나 비어 있습니다."

            return 1
        fi

        compose config --quiet
    fi

    if [[ "$RABBITMQ" == true || "$REDIS" == true ]] || ((${#SERVICES[@]})); then
        if ! docker network inspect "$NETWORK" >/dev/null 2>&1; then
            log "Docker Network 생성: $NETWORK"

            docker network create "$NETWORK"
        fi
    fi
}

create_snapshot() {
    if ((${#SERVICES[@]} == 0)); then
        return
    fi

    phase "이전 이미지 및 실행 설정 보관"

    if [[ -f "$DIRTY_STATE" || -f "$ROLLBACK_PENDING" ]]; then
        warn "복구 상태에서는 신규 롤백 스냅샷을 생성하지 않습니다."

        return
    fi

    if [[ -z "$BASE" ||
          "${PREVIOUS_DEPLOYMENT_SHA:-}" != "$BASE" ||
          ! -f "${PREVIOUS_COMPOSE:-}" ||
          ! -f "${PREVIOUS_NGINX_CONF:-}" ]]; then

        warn "신뢰할 수 있는 이전 실행 설정이 없어 스냅샷 생성을 생략합니다."

        return
    fi

    mkdir -p "$ROLLBACK_ROOT"

    SNAPSHOT="$ROLLBACK_ROOT/$TARGET-$(date -u '+%Y%m%dT%H%M%S')-$RANDOM"

    python3 "$SNAPSHOT_SCRIPT" \
        --compose "$PREVIOUS_COMPOSE" \
        --destination "$SNAPSHOT" \
        --target "$TARGET" \
        --compose-source previous \
        --nginx-conf "$PREVIOUS_NGINX_CONF"

    if ! snapshot_is_complete; then
        warn "불완전한 스냅샷: 자동 롤백에 사용할 수 없습니다."
    fi
}

deploy_rabbitmq() {
    if [[ "$RABBITMQ" == false ]] && ((${#SERVICES[@]} == 0)); then
        return
    fi

    phase "RabbitMQ 검증"

    FAILED_CONTAINER="$RABBITMQ_CONTAINER"

    if [[ "$RABBITMQ" == true ]] ||
       ! running "$RABBITMQ_CONTAINER"; then

        mark_deployment_dirty

        run_logged rabbitmq-start rabbitmq_compose up -d
    else
        log "RabbitMQ is already running."
    fi

    check_rabbitmq_health
    check_rabbitmq_credentials
}

deploy_redis() {
    if [[ "$REDIS" == false ]] && ((${#SERVICES[@]} == 0)); then
        return
    fi

    phase "Redis 검증"

    FAILED_CONTAINER="$REDIS_CONTAINER"

    if [[ "$REDIS" == true ]] ||
       ! running "$REDIS_CONTAINER"; then

        mark_deployment_dirty

        run_logged redis-start redis_compose up -d
    else
        log "Redis is already running."
    fi

    check_redis_health
    check_redis_credentials
}

deploy_applications() {
    if ((${#SERVICES[@]} == 0)); then
        return
    fi

    if ((${#BUILD[@]})); then
        phase "애플리케이션 빌드"

        log "Building: ${BUILD[*]}"

        run_logged build \
            env "COMPOSE_PARALLEL_LIMIT=${DEV_BUILD_PARALLELISM:-1}" \
            docker compose -f "$COMPOSE" --progress plain build "${BUILD[@]}"
    fi

    if ((${#APP_SERVICES[@]})); then
        phase "애플리케이션 시작"

        mark_deployment_dirty

        run_logged apps-start \
            compose up \
            -d \
            --no-build \
            --no-deps \
            "${APP_SERVICES[@]}"
    fi

    phase "애플리케이션 헬스체크"

    local app

    for app in "${APPS[@]}"; do
        check_app_health "$app"
    done
}

deploy_nginx() {
    if [[ "$NGINX" != true ]]; then
        return
    fi

    phase "Nginx 설정 검증 및 갱신"

    FAILED_CONTAINER='framey-dev-nginx'

    local nginx_image

    nginx_image=$(compose config --format json | python3 -c '
import json
import sys

print(json.load(sys.stdin)["services"]["nginx"]["image"])
')

    run_logged nginx-config docker run --rm \
        --network "$NETWORK" \
        --mount "type=bind,source=$ROOT/framey-infrastructure/nginx/default.conf,target=/etc/nginx/conf.d/default.conf,readonly" \
        --mount "type=bind,source=/etc/letsencrypt,target=/etc/letsencrypt,readonly" \
        --mount "type=bind,source=${DEV_AUTH_FILE:-/etc/framey/dev.htpasswd},target=/etc/nginx/dev.htpasswd,readonly" \
        "$nginx_image" \
        nginx -t

    mark_deployment_dirty

    run_logged nginx-start compose up \
        -d \
        --no-build \
        --no-deps \
        --force-recreate \
        nginx
}

verify_nginx() {
    phase "Nginx 검증"

    FAILED_CONTAINER='framey-dev-nginx'

    if ! running framey-dev-nginx; then
        error "Nginx container is not running."

        return 1
    fi

    run_logged nginx-test docker exec framey-dev-nginx nginx -t

    if [[ "$NGINX" == false ]] && ((${#APP_SERVICES[@]})); then
        mark_deployment_dirty

        run_logged nginx-reload docker exec framey-dev-nginx nginx -s reload
    fi

    docker exec framey-dev-nginx \
        wget -T "$HEALTH_TIMEOUT" -qO- \
        http://127.0.0.1/health >/dev/null

    log "Nginx Health Check passed."
}

verify_swagger() {
    phase "Swagger 검증"

    FAILED_CONTAINER='framey-dev-swagger'

    local attempt

    for attempt in {1..20}; do
        if docker exec framey-dev-swagger \
            wget -T "$HEALTH_TIMEOUT" -qO- \
            http://127.0.0.1:8080/ \
            >/dev/null 2>"$LOG_DIR/health-swagger.stderr"; then

            log "Swagger Health Check passed."

            return 0
        fi

        if ((attempt < 20)); then
            sleep 3
        fi
    done

    error "Swagger 헬스체크 실패"

    tail -n 10 "$LOG_DIR/health-swagger.stderr" >&2 || true

    return 1
}

request_https() {
    framey_curl \
        --fail \
        --silent \
        --show-error \
        --retry 12 \
        --retry-all-errors \
        --retry-delay 5 \
        --max-time 10 \
        "$@"
}

verify_openapi() {
    local app=$1
    local response="$LOG_DIR/openapi-$app.json"

    phase "OpenAPI 검증: $app"

    FAILED_CONTAINER="framey-dev-$app"

    request_https "$BASE_URL/api-docs/$app" >"$response"

    python3 - "$response" "$BASE_URL" <<'PY'
import json
import sys

with open(sys.argv[1], encoding="utf-8") as source:
    document = json.load(source)

if not isinstance(document, dict):
    sys.exit("Invalid OpenAPI document")

if not document.get("openapi"):
    sys.exit("Missing OpenAPI version")

if not isinstance(document.get("paths"), dict):
    sys.exit("Missing OpenAPI paths")

servers = document.get("servers", [])

if not isinstance(servers, list):
    sys.exit("Invalid OpenAPI servers")

for server in servers:
    if not isinstance(server, dict):
        sys.exit("Invalid OpenAPI server")

    if server.get("url") not in ("/", sys.argv[2]):
        sys.exit("Unexpected OpenAPI server URL")
PY

    log "OpenAPI verification passed: $app"
}

verify_nginx_access_log() {
    local app=$1
    local trace_id=$2
    local file="$LOG_DIR/nginx-access-$app.log"
    local attempt

    FAILED_CONTAINER='framey-dev-nginx'

    for attempt in {1..5}; do
        docker logs \
            --since "$DEPLOY_SINCE" \
            framey-dev-nginx >"$file" 2>&1 || true

        if grep -Eq \
            "\"[A-Z]+ /api-docs/$app [^\"]*\" .*traceId=${trace_id}([[:space:]]|$)" \
            "$file"; then

            log "$app Nginx access log TraceId 출력 확인"

            return 0
        fi

        if ((attempt < 5)); then
            sleep 1
        fi
    done

    error "$app Nginx access log에서 traceId=$trace_id 를 찾지 못했습니다."

    tail -n 5 "$file" >&2 || true

    return 1
}

verify_trace_id() {
    local app=$1
    local trace_id="deploy-${TARGET:0:12}-$app-$$"
    local headers="$LOG_DIR/trace-$app.headers"

    phase "TraceId 검증: $app"

    FAILED_CONTAINER="framey-dev-$app"

    framey_curl \
        --fail \
        --silent \
        --show-error \
        --max-time 10 \
        -H "X-Trace-Id: $trace_id" \
        -D "$headers" \
        "$BASE_URL/api-docs/$app" >/dev/null

    python3 - "$headers" "$trace_id" <<'PY'
import pathlib
import sys

headers = pathlib.Path(sys.argv[1]).read_text().splitlines()

values = [
    line.split(":", 1)[1].strip()
    for line in headers
    if line.lower().startswith("x-trace-id:")
]

if values != [sys.argv[2]]:
    sys.exit("X-Trace-Id propagation failed")
PY

    log "$app 요청/응답 TraceId 전달 정상"

    verify_nginx_access_log "$app" "$trace_id"
}

verify_external_services() {
    if ((${#SERVICES[@]} == 0)); then
        return
    fi

    verify_nginx
    verify_swagger

    phase "외부 HTTPS 검증"

    verify_https_access_control "$BASE_URL"
    request_https "$BASE_URL/" >/dev/null

    if [[ "$NGINX" == true || "$SWAGGER" == true ]]; then
        VERIFY_APPS=(member collage archive)
    else
        VERIFY_APPS=("${APPS[@]}")
    fi

    local app

    for app in "${VERIFY_APPS[@]}"; do
        if [[ " ${APPS[*]:-} " != *" $app "* ]]; then
            check_app_health "$app"
        fi

        verify_openapi "$app"
        verify_trace_id "$app"
    done
}

verify_rabbitmq_dependencies() {
    if [[ "$RABBITMQ" != true ]]; then
        return
    fi

    phase "RabbitMQ 연동 검증"

    if [[ "$MEMBER" == false ]]; then
        check_app_health member
    fi

    if [[ "$COLLAGE" == false ]]; then
        check_app_health collage
    fi

    if [[ "$ARCHIVE" == false ]]; then
        check_app_health archive
    fi
}

verify_redis_dependencies() {
    if [[ "$REDIS" != true ]]; then
        return
    fi

    phase "Redis 연동 검증"

    if [[ "$MEMBER" == false ]]; then
        check_app_health member
    fi
}

verify_runtime() {
    if [[ "$MEMBER" != true ]]; then
        return
    fi

    phase "Member 런타임 설정 검증"

    FAILED_CONTAINER='framey-dev-member'

    docker exec framey-dev-member \
        wget -T "$HEALTH_TIMEOUT" -qO- \
        http://127.0.0.1:8081/actuator/info \
        >"$LOG_DIR/member-info.json"

    python3 "$VERIFY_RUNTIME_SCRIPT" "$LOG_DIR/member-info.json"
}

record_success() {
    phase "배포 결과 기록"

    printf '%s\n' "$TARGET" >"$STATE.tmp"
    mv "$STATE.tmp" "$STATE"

    rm -f "$DIRTY_STATE" "$ROLLBACK_PENDING"

    log "성공 배포 SHA 기록 완료"
}

prune_snapshots() {
    phase "오래된 롤백 스냅샷 정리"

    if [[ ! -d "$ROLLBACK_ROOT" ]]; then
        return
    fi

    if ! python3 "$PRUNE_SCRIPT" \
        --root "$ROLLBACK_ROOT" \
        --keep "${ROLLBACK_KEEP:-3}" \
        --protect "${SNAPSHOT:-}"; then

        warn "스냅샷 정리 실패: 배포 결과에는 영향 없음"
    fi
}

cleanup_docker_resources() {
    phase "미사용 Docker 리소스 정리"

    if [[ -d "$ROLLBACK_ROOT" ]]; then
        if ! python3 "$MAINTENANCE_DIR/prune-sha-images.py" \
            --root "$ROLLBACK_ROOT" \
            --target "$TARGET" \
            >"$LOG_DIR/sha-image-prune.log" 2>&1; then

            warn "이전 SHA 이미지 정리 실패: 배포 결과에는 영향 없음"
        fi
    fi

    if ! docker image prune -f \
        >"$LOG_DIR/image-prune.log" 2>&1; then

        warn "dangling 이미지 정리 실패: 배포 결과에는 영향 없음"
    fi

    if ! docker builder prune -f \
        --filter "until=${DOCKER_BUILD_CACHE_RETENTION:-72h}" \
        >"$LOG_DIR/builder-prune.log" 2>&1; then

        warn "BuildKit 캐시 정리 실패: 배포 결과에는 영향 없음"
    fi

    docker system df >"$LOG_DIR/docker-disk-usage.log" 2>&1 || true
}

main() {
    validate_dependencies
    acquire_lock

    verify_dispatcher_version
    validate_target

    detect_changed_services
    collect_services

    if [[ "$RABBITMQ" == false && "$REDIS" == false ]] && ((${#SERVICES[@]} == 0)); then
        log "컨테이너 배포가 필요한 변경 사항이 없습니다."

        record_success

        return
    fi

    validate_environment
    create_snapshot

    deploy_rabbitmq
    deploy_redis
    deploy_applications
    deploy_nginx

    verify_external_services
    verify_rabbitmq_dependencies
    verify_redis_dependencies
    verify_runtime

    record_success
    prune_snapshots
    cleanup_docker_resources

    phase "Deployment Completed"

    echo "======================================="
    echo "✅ FRAMEY DEV DEPLOYMENT SUCCESSFUL"
    echo "SHA: $TARGET"
    echo "======================================="

    log "배포 성공: total=$((SECONDS - DEPLOY_STARTED))s"
    log "상세 로그 디렉터리: $LOG_DIR"
}

main
