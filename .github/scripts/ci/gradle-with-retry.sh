#!/usr/bin/env bash

set -euo pipefail

SECONDS=0

abort() {
    echo "$* (${SECONDS}초)" >&2
    exit 1
}

# Docker 빌드 컨텍스트에는 .git이 없으므로 git 대신 스크립트 위치로 루트를 구한다.
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)" \
    || abort "프로젝트 루트 경로를 확인할 수 없습니다."

cd "$ROOT_DIR" \
    || abort "프로젝트 루트로 이동할 수 없습니다."

readonly MAX_ATTEMPTS=3
readonly BASE_DELAY=20

readonly REPOSITORY_PATTERN='(repo\.maven\.apache\.org|repo1\.maven\.org|plugins\.gradle\.org|services\.gradle\.org|downloads\.gradle\.org|plugins-artifacts\.gradle\.org)'
readonly RATE_LIMIT_PATTERN='(http[^0-9]*429|status code[^0-9]*429|429[[:space:]]+too many requests)'

is_rate_limited() {
    local output_file="$1"

    awk \
        -v repository="$REPOSITORY_PATTERN" \
        -v rate_limit="$RATE_LIMIT_PATTERN" \
        '
        {
            line = tolower($0)

            if (line ~ /^failure:/) {
                failure = 1
                found = 0
            }

            if (failure && line ~ repository && line ~ rate_limit) {
                found = 1
            }
        }
        END {
            exit !found
        }
        ' "$output_file"
}

echo "Gradle 검증 시작"
echo "Gradle 실행 환경 확인"

[[ $# -gt 0 ]] \
    || abort "실행할 Gradle Task가 없습니다."

[[ -x ./gradlew ]] \
    || abort "Gradle Wrapper를 실행할 수 없습니다."

OUTPUT="$(mktemp)" \
    || abort "Gradle 실행 로그를 저장할 임시 파일 생성 실패"

trap 'rm -f "$OUTPUT"' EXIT

echo "Gradle 실행 환경 확인 완료"

echo "Gradle 실행 인자:"
printf '   %s\n' "$@"

echo "최대 실행 횟수: ${MAX_ATTEMPTS}회"

for ((attempt = 1; attempt <= MAX_ATTEMPTS; attempt++)); do

    if ((attempt == 1)); then
        echo "➡️ Gradle 실행 중 (${attempt}/${MAX_ATTEMPTS})"
    else
        echo "🔂 Gradle 재실행 중 (${attempt}/${MAX_ATTEMPTS})"
    fi

    if ./gradlew "$@" \
        --no-daemon \
        --build-cache \
        --console=plain \
        2>&1 | tee "$OUTPUT"; then

        echo "✅ Gradle 실행 완료 (${SECONDS}초)"
        exit 0

    else
        statuses=("${PIPESTATUS[@]}")
    fi

    gradle_code="${statuses[0]}"
    tee_code="${statuses[1]}"

    if ((tee_code != 0)); then
        echo "🔴 Gradle 실행 로그 저장 실패 (${SECONDS}초)" >&2
        exit "$tee_code"
    fi

    echo "🔴 Gradle 실행 실패 원인 확인 중..."
    if ! is_rate_limited "$OUTPUT"; then
        echo "🔴 Gradle 실행 실패 — Rate Limit 재시도 대상 아님 (${SECONDS}초)" >&2
        exit "$gradle_code"
    fi

    echo "🟠 Maven/Gradle 저장소 HTTP 429 감지"

    if ((attempt >= MAX_ATTEMPTS)); then
        echo "🔴 Gradle 최대 실행 횟수 초과 (${SECONDS}초)" >&2
        exit "$gradle_code"
    fi

    delay=$((attempt * BASE_DELAY))

    echo "${delay}초 후 Gradle을 재실행합니다."

    sleep "$delay"

done
