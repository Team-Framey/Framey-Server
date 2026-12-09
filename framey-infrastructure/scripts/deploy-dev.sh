#!/usr/bin/env bash
# FRAMEY DEV 환경 배포 실행 스크립트

set -Eeuo pipefail

ROOT=/home/ec2-user/Framey-Server
cd "$ROOT"

STATE="$ROOT/.git/framey-dev-success"
TARGET=${1:?Deployment SHA required}

COMPOSE=framey-infrastructure/docker/dev/docker-compose.dev.yaml
RABBITMQ_COMPOSE=framey-infrastructure/docker/dev/docker-compose.rabbitmq.yml
NETWORK=framey-dev
RABBITMQ_CONTAINER=framey-dev-rabbitmq
BASE_URL=https://dev-swagger.framey.kr

SERVICES=()
APP_SERVICES=()
BUILD=()
APPS=()
VERIFY_APPS=()
UNMAPPED=()
CHANGED=()

MEMBER=false
COLLAGE=false
ARCHIVE=false
SWAGGER=false
NGINX=false
RABBITMQ=false

FULL=false
BASE=''

# Docker Compose 실행
compose() {
    docker compose -f "$COMPOSE" "$@"
}

rabbitmq_compose() {
    docker compose -f "$RABBITMQ_COMPOSE" "$@"
}

# 컨테이너 실행 상태 확인
running() {
    [[ $(docker inspect -f '{{.State.Running}}' "$1" 2>/dev/null) == true ]]
}

# Spring Boot Health Check
check_app_health() {
    local app=$1
    local port
    local attempt

    case "$app" in
        member) port=8081 ;;
        collage) port=8082 ;;
        archive) port=8083 ;;
        *)
            echo "ERROR: Unknown application: $app" >&2
            return 1
            ;;
    esac

    echo "✅ Health Check: $app"

    for attempt in {1..40}; do
        if docker exec "framey-dev-$app" \
            wget -T 5 -qO- \
            "http://127.0.0.1:$port/actuator/health" \
            | grep -Eq '^[[:space:]]*\{[[:space:]]*"status"[[:space:]]*:[[:space:]]*"UP"'; then

            echo "☑️ Health Check passed: $app"
            return 0
        fi

        sleep 5
    done

    echo "ERROR: Health Check failed: $app" >&2
    return 1
}

# RabbitMQ Health Check
check_rabbitmq_health() {
    local attempt
    local status

    echo "RabbitMQ Health Check"

    for attempt in {1..40}; do
        status=$(docker inspect \
            -f '{{.State.Health.Status}}' \
            "$RABBITMQ_CONTAINER" 2>/dev/null || echo missing)

        if [[ "$status" == healthy ]]; then
            echo "☑️ RabbitMQ Health Check passed"
            return 0
        fi

        echo "🐇 RabbitMQ status: $status ($attempt/40)"

        sleep 5
    done

    echo "ERROR: RabbitMQ Health Check failed" >&2
    return 1
}

# 앱이 사용할 RabbitMQ 계정이 브로커에 실제로 존재하는지 확인
check_rabbitmq_credentials() {
    echo "🔑 RabbitMQ 계정 검증"

    if ! docker exec "$RABBITMQ_CONTAINER" \
        rabbitmqctl authenticate_user \
        "$DEV_RABBITMQ_USER" "$DEV_RABBITMQ_PASSWORD" > /dev/null 2>&1; then

        echo "ERROR: DEV_RABBITMQ_USER/PASSWORD 로 브로커 인증에 실패했습니다." >&2
        echo "볼륨의 기존 계정과 다릅니다. rabbitmqctl 로 계정을 변경하거나 값을 기존 계정에 맞춰주세요." >&2
        return 1
    fi
    echo "➡️ RabbitMQ 계정 검증 통과"
}

# 배포 실패 처리
failed() {
    local code=$?

    trap - ERR

    echo "=======================================" >&2
    echo "⛔️ FRAMEY DEV DEPLOYMENT FAILED" >&2
    echo "Target SHA: $TARGET" >&2
    echo "Exit Code: $code" >&2
    echo "=======================================" >&2

    echo "⚠️ WARNING: 일부 컨테이너에는 이미 새 버전이 배포되었을 수 있습니다." >&2
    echo "☑️ 마지막 성공 배포 SHA는 변경되지 않습니다." >&2

    echo "🐳 Docker Compose Status:" >&2

    compose ps -a >&2 || true

    if ((${#SERVICES[@]})); then
        echo "🐳 Application Container Logs:" >&2

        compose logs \
            --no-color \
            --tail=80 \
            "${SERVICES[@]}" >&2 || true
    fi

    echo "🐇 RabbitMQ Container Status:" >&2

    docker ps -a \
        --filter "name=^/${RABBITMQ_CONTAINER}$" >&2 || true

    echo "🐇 RabbitMQ Container Logs:" >&2

    docker logs \
        --tail=80 \
        "$RABBITMQ_CONTAINER" >&2 || true

    exit "$code"
}

trap failed ERR

echo "✅ 배포 대상 커밋 검증"

[[ "$TARGET" =~ ^[0-9a-f]{40}$ ]] || {
    echo "ERROR: Invalid deployment SHA: $TARGET" >&2
    exit 1
}

HEAD=$(git rev-parse HEAD)

if [[ "$HEAD" != "$TARGET" ]]; then
    echo "ERROR: 현재 커밋 SHA($HEAD)와 배포 대상 SHA($TARGET)가 일치하지 않습니다." >&2
    echo "⚠️ WARNING: deploy-dispatch.sh를 통해 배포를 실행해 주세요." >&2

    exit 1
fi

echo "☑️ 배포 대상 커밋 SHA: $TARGET"

if [[ -f "$STATE" ]]; then
    BASE=$(cat "$STATE")
fi

echo "📌 마지막 성공 배포 SHA: ${BASE:-none}"

echo "✅ 전체 배포 필요 여부 확인"
if [[ "${FORCE_FULL:-false}" == "true" ]]; then
    echo "FORCE_FULL 활성화: 전체 배포 진행"
    FULL=true

elif [[ -z "$BASE" ]] || \
     ! git cat-file -e "$BASE^{commit}" 2>/dev/null; then

    echo "이전 배포 이력 확인 불가: 전체 배포 진행"
    FULL=true

elif ! git merge-base --is-ancestor "$BASE" "$TARGET"; then

    if git merge-base --is-ancestor "$TARGET" "$BASE"; then
        echo "⏭️ 최신 커밋이 이미 배포되어 있어 배포를 건너뜁니다."
        exit 0
    fi

    echo "⚠️ WARNING: 배포 이력이 분기되어 전체 배포를 진행합니다."
    FULL=true
fi

if [[ "$FULL" == true ]]; then
    echo "🚀 전체 서비스 배포"

    MEMBER=true
    COLLAGE=true
    ARCHIVE=true
    SWAGGER=true
    NGINX=true
    RABBITMQ=true

else
    echo "✅ 변경 파일 확인 및 배포 대상 결정"

    DIFF_FILE=$(mktemp)

    if ! git diff \
        --name-only \
        --no-renames \
        -z \
        "$BASE" \
        "$TARGET" > "$DIFF_FILE"; then

        rm -f "$DIFF_FILE"

        echo "ERROR: Failed to detect changed files" >&2

        false
    fi

    while IFS= read -r -d '' file; do
        CHANGED+=("$file")
        matched=true

        case "$file" in

            # 빌드 검증 전용 설정
            framey-common/checkstyle/*)
                ;;

            # 공통 모듈 및 빌드 설정
            framey-common/*|\
            framey-monitoring/*|\
            build.gradle|\
            settings.gradle|\
            gradle.properties|\
            gradle/*|\
            gradlew|\
            gradlew.bat|\
            .dockerignore)
                MEMBER=true
                COLLAGE=true
                ARCHIVE=true
                ;;

            # Member Service
            framey-application/member-service/*)
                MEMBER=true
                ;;

            # Collage Service
            framey-application/collage-service/*)
                COLLAGE=true
                ;;

            # Archive Service
            framey-application/archive-service/*)
                ARCHIVE=true
                ;;

            # Swagger Service
            framey-infrastructure/swagger-dev/*)
                SWAGGER=true
                ;;

            # Nginx
            framey-infrastructure/nginx/*)
                NGINX=true
                ;;

            # RabbitMQ 독립 Compose (아래 공통 배포 인프라 규칙보다 먼저 매칭되어야 함)
            framey-infrastructure/docker/dev/docker-compose.rabbitmq.yml)
                RABBITMQ=true
                ;;

            # 공통 배포 인프라
            framey-infrastructure/docker/dev/*|\
            framey-infrastructure/scripts/*|\
            framey-infrastructure/systemd/*|\
            .github/workflows/dev-deploy.yaml)

                MEMBER=true
                COLLAGE=true
                ARCHIVE=true
                SWAGGER=true
                NGINX=true
                ;;

            # DEV 배포 제외 파일
            .github/*|\
            .claude/*|\
            docs/*|\
            guide-docs/*|\
            claude-review-docs/*|\
            CLAUDE.md|\
            COMPOUND_ENGINEERING.md|\
            README.md|\
            .coderabbit.yaml|\
            .gitattributes|\
            .gitignore|\
            .githooks/*|\
            framey-infrastructure/docker/local/*|\
            framey-infrastructure/docker/test/*)
                ;;

            *)
                matched=false
                ;;
        esac

        if [[ "$matched" == false ]]; then
            UNMAPPED+=("$file")
        fi

    done < "$DIFF_FILE"

    rm -f "$DIFF_FILE"
fi

if ((${#UNMAPPED[@]})); then
    echo "⚠️ WARNING: 배포 규칙에 매핑되지 않은 변경 파일 ${#UNMAPPED[@]}개:" >&2
    printf '  - %s\n' "${UNMAPPED[@]}" >&2
fi

# 배포 대상 구성
echo "🎯 배포할 서비스 결정"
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

if ((${#CHANGED[@]})) && \
   ((${#SERVICES[@]} == 0)) && \
   [[ "$RABBITMQ" == false ]]; then

    echo "⏭️ 변경된 파일이 있으나 배포 대상 서비스가 없습니다."
    printf '  - %s\n' "${CHANGED[@]}"
fi

echo "======================================="
echo "FRAMEY DEV DEPLOYMENT"
echo "BASE: ${BASE:-none}"
echo "TARGET: $TARGET"
echo "SERVICES: ${SERVICES[*]:-none}"
echo "RABBITMQ: $RABBITMQ"
echo "======================================="

if [[ "$RABBITMQ" == true ]] || ((${#SERVICES[@]})); then
    echo "✅ Docker Network 확인: $NETWORK"

    if ! docker network inspect "$NETWORK" >/dev/null 2>&1; then
        echo "🐳 Docker Network 생성: $NETWORK"

        docker network create "$NETWORK"
    fi
fi

if ((${#SERVICES[@]})); then
    echo "✅ Application Compose 설정 검증"

    compose config --quiet
fi

if [[ "$RABBITMQ" == true ]] || ((${#SERVICES[@]})); then
    echo "✅ RabbitMQ Compose 설정 검증"

    rabbitmq_compose config --quiet
fi

# 필수 환경변수 검증 (빈 값이 compose에 주입되어 인증 실패로 이어지는 것을 방지)
if [[ "$RABBITMQ" == true ]] || ((${#SERVICES[@]})); then
    echo "✅ RabbitMQ 환경변수 검증"

    for name in \
        DEV_RABBITMQ_HOST \
        DEV_RABBITMQ_PORT \
        DEV_RABBITMQ_USER \
        DEV_RABBITMQ_PASSWORD; do

        if [[ -z "${!name:-}" ]]; then
            echo "ERROR: Required environment variable is empty: $name" >&2

            false
        fi
    done
fi

if ((${#APPS[@]})); then
    echo "✅ DB 환경변수 검증"

    for name in \
        DEV_DB_URL \
        DEV_DB_USER \
        DEV_DB_PASSWORD; do

        if [[ -z "${!name:-}" ]]; then
            echo "ERROR: Required environment variable is empty: $name" >&2

            false
        fi
    done
fi

# RabbitMQ 독립 배포
if [[ "$RABBITMQ" == true ]] || ((${#SERVICES[@]})); then

    if [[ "$RABBITMQ" == true ]] || \
       ! running "$RABBITMQ_CONTAINER"; then

        echo "🐇 RabbitMQ 설정 적용 및 컨테이너 실행"

        rabbitmq_compose up -d

    else
        echo "🐇 RabbitMQ is already running"
    fi

    check_rabbitmq_health
    check_rabbitmq_credentials
fi

# 애플리케이션 배포
if ((${#SERVICES[@]})); then

    if ((${#BUILD[@]})); then
        echo "⏩️ Building: ${BUILD[*]}"

        compose build "${BUILD[@]}"
    fi

    if ((${#APP_SERVICES[@]})); then
        echo "🚀 Starting: ${APP_SERVICES[*]}"

        compose up \
            -d \
            --no-build \
            --no-deps \
            "${APP_SERVICES[@]}"
    fi

    for app in "${APPS[@]}"; do
        check_app_health "$app"
    done

    if [[ "$NGINX" == true ]]; then
        echo "✅ Nginx 설정 검증"

        docker run --rm \
            --network "$NETWORK" \
            -v "$ROOT/framey-infrastructure/nginx/dev/default.conf:/etc/nginx/conf.d/default.conf:ro" \
            -v /etc/letsencrypt:/etc/letsencrypt:ro \
            nginx:1.27-alpine \
            nginx -t

        echo "🚀 Starting Nginx"

        compose up \
            -d \
            --no-build \
            --no-deps \
            --force-recreate \
            nginx
    fi

    if ! running framey-dev-nginx; then
        echo "ERROR: Nginx container is not running" >&2

        false
    fi

    if ! running framey-dev-swagger; then
        echo "ERROR: Swagger container is not running" >&2

        false
    fi

    docker exec framey-dev-nginx nginx -t

    echo "🔄 Reloading Nginx"
    docker exec framey-dev-nginx nginx -s reload

    echo "✅ Nginx Health Check"

    docker exec framey-dev-nginx \
        wget -T 5 -qO- \
        http://127.0.0.1/health > /dev/null

    echo "☑️ Nginx Health Check passed"

    echo "✅ Swagger Health Check"

    swagger_healthy=false

    for attempt in {1..20}; do
        if docker exec framey-dev-swagger \
            wget -T 5 -qO- \
            http://127.0.0.1:8080/ > /dev/null; then

            swagger_healthy=true
            break
        fi

        sleep 3
    done

    if [[ "$swagger_healthy" != true ]]; then
        echo "ERROR: Swagger Health Check failed" >&2

        false
    fi

    echo "☑️ Swagger Health Check passed"

    echo "✅ 외부 HTTPS 접속 검증"

    curl \
        --fail \
        --silent \
        --show-error \
        --retry 12 \
        --retry-all-errors \
        --retry-delay 5 \
        --max-time 10 \
        "$BASE_URL/" > /dev/null

    echo "☑️ HTTPS verification passed"

    if [[ "$NGINX" == true || "$SWAGGER" == true ]]; then
        VERIFY_APPS=(member collage archive)

    else
        VERIFY_APPS=("${APPS[@]}")
    fi

    for app in "${VERIFY_APPS[@]}"; do
        echo "OpenAPI 문서 검증: $app"

        response=$(mktemp)

        curl \
            --fail \
            --silent \
            --show-error \
            --retry 12 \
            --retry-all-errors \
            --retry-delay 5 \
            --max-time 10 \
            "$BASE_URL/api-docs/$app" > "$response"

        python3 - "$response" <<'PY'
import json
import sys

with open(sys.argv[1], encoding="utf-8") as source:
    document = json.load(source)

assert document.get("openapi"), "Missing OpenAPI version"

assert isinstance(document.get("paths"), dict), "Missing OpenAPI paths"

for server in document.get("servers", []):
    assert server["url"] in (
        "/",
        "https://dev-swagger.framey.kr"
    ), server
PY

        rm -f "$response"

        echo "☑️ OpenAPI verification passed: $app"
    done
fi

# RabbitMQ 변경 시 연동 서비스 검증
if [[ "$RABBITMQ" == true ]]; then
    echo "✅ RabbitMQ 연동 서비스 상태 확인"

    if [[ "$MEMBER" == false ]]; then
        check_app_health member
    fi

    if [[ "$COLLAGE" == false ]]; then
        check_app_health collage
    fi

    if [[ "$ARCHIVE" == false ]]; then
        check_app_health archive
    fi
fi

# 성공 배포 SHA 기록
printf '%s\n' "$TARGET" > "$STATE.tmp"

mv "$STATE.tmp" "$STATE"

echo "======================================="
echo "FRAMEY DEV DEPLOYMENT SUCCESSFUL"
echo "SHA: $TARGET"
echo "======================================="
