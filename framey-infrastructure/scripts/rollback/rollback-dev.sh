#!/usr/bin/env bash

set -Eeuo pipefail
umask 077

readonly ROOT="${FRAMEY_ROOT:-/home/ec2-user/Framey-Server}"
readonly SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

readonly WAIT_TIMEOUT=240
readonly HEALTH_TIMEOUT=5
readonly HTTPS_TIMEOUT=10

readonly BASE_URL="https://dev-swagger.framey.kr"
readonly RABBITMQ_CONTAINER="framey-dev-rabbitmq"
readonly PENDING_FILE="$ROOT/.git/framey-dev-rollback-pending"

SNAPSHOT="${1:?Usage: rollback-dev.sh <snapshot-directory>}"

source "$SCRIPT_DIR/../lib/https-auth.sh"

phase() {
    printf '\n========== %s ==========\n' "$1"
}

info() {
    printf '%s\n' "$1"
}

warn() {
    printf '%s\n' "$1" >&2
}

error() {
    printf '%s\n' "$1" >&2
}

on_error() {
    local exit_code="$1"
    local line_number="$2"

    error "Rollback failed at line ${line_number} (exit code: ${exit_code})"

    exit "$exit_code"
}

trap 'on_error "$?" "$LINENO"' ERR

validate_schema_compatibility() {
    phase "Validate Schema Compatibility"

    warn "Application 롤백은 DB 스키마와 데이터를 복원하지 않습니다."

    if [[ "${ROLLBACK_SCHEMA_COMPATIBLE:-false}" != true ]]; then
        error "Database schema compatibility must be confirmed."
        error "Set ROLLBACK_SCHEMA_COMPATIBLE=true after verification."
        exit 1
    fi

    echo "Database schema compatibility confirmed."
}

acquire_deployment_lock() {
    phase "Acquire Deployment Lock"

    echo "동시 배포 및 롤백 실행을 방지하기 위해 Lock을 확인합니다."

    source "$SCRIPT_DIR/../lib/deployment-lock.sh"

    ensure_deployment_lock "$ROOT"
}

validate_snapshot() {
    phase "Validate Rollback Snapshot"

    SNAPSHOT=$(python3 - "$ROOT" "$SNAPSHOT" <<'PY'
import json
import pathlib
import re
import stat
import subprocess
import sys


SERVICES = {
    "member-dev",
    "collage-dev",
    "archive-dev",
    "swagger-dev",
    "nginx",
}

SNAPSHOT_ID = re.compile(
    r"[0-9a-f]{40}-[0-9]{8}T[0-9]{6}-[0-9]+"
)

IMAGE_ID = re.compile(r"sha256:[0-9a-f]{64}")


def fail(message):
    sys.exit(f"{message}")


root = pathlib.Path(sys.argv[1]) / ".git/framey-dev-rollbacks"
snapshot = pathlib.Path(sys.argv[2])

if root.is_symlink() or snapshot.is_symlink():
    fail("Symbolic link snapshot paths are not allowed")

root = root.resolve()
snapshot = snapshot.resolve()

if snapshot.parent != root:
    fail("Invalid rollback snapshot directory")

if not SNAPSHOT_ID.fullmatch(snapshot.name):
    fail("Invalid rollback snapshot ID")

for name in ("compose.json", "manifest.json", "default.conf"):
    path = snapshot / name

    if path.is_symlink() or not path.is_file():
        fail(f"Invalid snapshot file: {name}")

    if path.stat().st_size == 0:
        fail(f"Empty snapshot file: {name}")

    if stat.S_IMODE(path.stat().st_mode) & 0o077:
        fail(f"Insecure snapshot file permissions: {name}")

try:
    manifest = json.loads(
        (snapshot / "manifest.json").read_text(encoding="utf-8")
    )

    compose = json.loads(
        (snapshot / "compose.json").read_text(encoding="utf-8")
    )

    if manifest.get("complete") is not True:
        fail("Incomplete snapshot; manual recovery required")

    if manifest.get("composeSource") != "previous":
        fail("Snapshot must use the previous Compose configuration")

    if manifest.get("missing") != []:
        fail("Snapshot contains missing services")

    images = manifest["images"]
    services = compose["services"]

    if set(images) != SERVICES or set(services) != SERVICES:
        fail("Snapshot must contain all five DEV services")

    for service in sorted(SERVICES):
        image = images[service]

        expected_tag = (
            f"framey-rollback/{service}:{snapshot.name}"
        )

        if image["tag"] != expected_tag:
            fail(f"Invalid rollback image tag: {service}")

        if not IMAGE_ID.fullmatch(image["image_id"]):
            fail(f"Invalid rollback image ID: {service}")

        if services[service].get("image") != expected_tag:
            fail(f"Compose image mismatch: {service}")

        if "build" in services[service]:
            fail(f"Build configuration is not allowed: {service}")

        if services[service].get("pull_policy") != "never":
            fail(f"Invalid pull policy: {service}")

        result = subprocess.run(
            [
                "docker",
                "image",
                "inspect",
                "--format",
                "{{.Id}}",
                expected_tag,
            ],
            capture_output=True,
            text=True,
            check=False,
        )

        if result.returncode != 0:
            fail(f"Rollback image is missing: {service}")

        if result.stdout.strip() != image["image_id"]:
            fail(f"Rollback image ID mismatch: {service}")

    mounts = [
        volume
        for volume in services["nginx"].get("volumes", [])
        if volume.get("target") == "/etc/nginx/conf.d/default.conf"
    ]

    if len(mounts) != 1:
        fail("Invalid Nginx configuration mount")

    mount = mounts[0]

    expected_source = str(
        snapshot / "default.conf"
    ).replace("$", "$$")

    if mount.get("source") != expected_source:
        fail("Nginx configuration source mismatch")

    if mount.get("read_only") is not True:
        fail("Nginx configuration mount must be read-only")

except (OSError, ValueError, KeyError, TypeError, AttributeError):
    fail("Invalid rollback snapshot configuration")

print(snapshot)
PY
    )

    echo "Snapshot validated: $SNAPSHOT"
}

verify_rabbitmq_precondition() {
    phase "Verify RabbitMQ"

    info "RabbitMQ 이미지·계정·볼륨·메시지는 롤백 대상이 아닙니다."

    local status

    status=$(docker inspect \
        -f '{{.State.Health.Status}}' \
        "$RABBITMQ_CONTAINER" 2>/dev/null || echo missing)

    if [[ "$status" != healthy ]]; then
        error "RabbitMQ is not healthy: $status"
        error "브로커를 먼저 수동 복구하세요."
        exit 1
    fi

    echo "RabbitMQ is healthy and left untouched."
}

mark_rollback_pending() {
    phase "Mark Rollback Pending"

    python3 - "$PENDING_FILE" "$SNAPSHOT" <<'PY'
import os
import pathlib
import sys
import tempfile


pending = pathlib.Path(sys.argv[1])
snapshot = sys.argv[2]

if pending.is_symlink():
    sys.exit("Invalid rollback pending file")

temporary = None

try:
    with tempfile.NamedTemporaryFile(
        mode="w",
        encoding="utf-8",
        dir=pending.parent,
        prefix=".rollback-pending-",
        delete=False,
    ) as output:
        temporary = pathlib.Path(output.name)

        output.write(snapshot + "\n")
        output.flush()

        os.fsync(output.fileno())

    os.replace(temporary, pending)

finally:
    if temporary is not None:
        temporary.unlink(missing_ok=True)
PY

    echo "Rollback pending marker created."
}

restore_containers() {
    phase "Restore Previous Containers"

    local compose="$SNAPSHOT/compose.json"

    info "Validating rollback Compose configuration."

    if ! docker compose -f "$compose" config --quiet 2>/dev/null; then
        error "Invalid rollback Compose configuration."
        exit 1
    fi

    mark_rollback_pending

    info "Restoring containers from rollback images."

    docker compose -f "$compose" up \
        -d \
        --no-build \
        --pull never \
        --force-recreate \
        --wait \
        --wait-timeout "$WAIT_TIMEOUT"

    echo "Previous containers restored."
}

verify_application_health() {
    phase "Verify Application Health"

    local entry
    local app
    local port

    for entry in member:8081 collage:8082 archive:8083; do
        app="${entry%:*}"
        port="${entry#*:}"

        echo "Checking ${app} service health."

        if ! docker exec "framey-dev-$app" \
            wget -T "$HEALTH_TIMEOUT" -qO- \
            "http://127.0.0.1:$port/actuator/health" |
            python3 -c '
import json
import sys

document = json.load(sys.stdin)

sys.exit(
    0 if isinstance(document, dict)
    and document.get("status") == "UP"
    else 1
)
'; then
            error "Health check failed: $app"
            exit 1
        fi

        echo "✅ Health check passed: $app"
    done
}

verify_nginx() {
    phase "Verify Nginx Configuration"

    docker exec framey-dev-nginx nginx -t
    docker exec framey-dev-nginx nginx -s reload

    echo "Nginx configuration verified and reloaded."
}

verify_https() {
    phase "Verify External HTTPS Endpoints"

    verify_https_access_control "$BASE_URL"

    echo "Checking Swagger UI."

    framey_curl \
        --fail \
        --silent \
        --show-error \
        --retry 3 \
        --retry-all-errors \
        --max-time "$HTTPS_TIMEOUT" \
        "$BASE_URL/" \
        >/dev/null

    echo "✅ Swagger UI verification passed."
    local app

    for app in member collage archive; do
        echo "Checking OpenAPI: $app"

        if ! framey_curl \
            --fail \
            --silent \
            --show-error \
            --retry 3 \
            --retry-all-errors \
            --max-time "$HTTPS_TIMEOUT" \
            "$BASE_URL/api-docs/$app" |
            python3 -c '
import json
import sys

document = json.load(sys.stdin)

valid = (
    isinstance(document, dict)
    and isinstance(document.get("openapi"), str)
    and isinstance(document.get("paths"), dict)
)

sys.exit(0 if valid else 1)
'; then
            error "OpenAPI verification failed: $app"
            exit 1
        fi

        echo "✅ OpenAPI verification passed: $app"
    done
}

main() {
    validate_schema_compatibility
    acquire_deployment_lock
    validate_snapshot
    validate_https_credentials
    verify_rabbitmq_precondition
    restore_containers
    verify_application_health
    verify_nginx
    verify_https

    phase "Rollback Completed"

    echo "Rollback successfully verified."

    info "Last successful deployment SHA remains unchanged."
    info "Rollback pending marker kept."
    warn "다음 배포는 전체 서비스 재배포로 진행됩니다."
}

main
