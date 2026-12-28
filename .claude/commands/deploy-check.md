---
description: Analyze which services will be redeployed on dev push based on changed files and deploy-dev.sh file rules.
argument-hint: "(optional) <description-of-changes>"
allowed-tools: Read, Grep, Glob, Bash
---

# Deploy Check

현재 변경 사항이 dev 배포 시 어떤 서비스를 재배포하는지 분석한다.

## 절차

### 1. 변경 파일 수집
- `git status` / `git diff --name-only`로 변경된 파일 목록을 확인한다.

### 2. 전체 배포 우선 판별
파일 규칙 적용 전에 전체 배포 상태인지 먼저 확인한다 — 아래 중 하나면 파일 분류 없이 앱 3개 + swagger + nginx + RabbitMQ + Redis 전체 배포다.
- `FORCE_FULL=true`, 마지막 성공 SHA 기록(`.git/framey-dev-success`) 없음(최초 배포), dirty 표식(`.git/framey-dev-deployment-dirty` — 실패한 배포가 남긴 미완료 표식), 롤백 pending(`.git/framey-dev-rollback-pending`), 배포 이력 분기(비선형 이력)

### 3. 배포 트리거 판별
`framey-infrastructure/scripts/deployment/deploy-dev.sh`의 `case` 파일 규칙으로 판별한다 (워크플로우에는 paths-filter가 없다. 규칙은 위에서 아래 순서로 첫 매칭이 적용된다).

- **`framey-common/checkstyle/**` → 배포 없음** (빌드 검증 전용 설정. 아래 공유 모듈 규칙보다 먼저 매칭됨)
- **공유 모듈 변경 시 앱 3개(member/collage/archive) 재배포** (swagger/nginx/RabbitMQ/Redis 제외):
  - `framey-common/**`(하위 `framey-web`, `framey-jpa` 포함, 단 `checkstyle/` 제외), `framey-monitoring/**`
  - `build.gradle`, `settings.gradle`, `gradle.properties`, `gradle/**`, `gradlew`, `gradlew.bat`, `.dockerignore`
  - `.github/scripts/ci/gradle-with-retry.sh` (`.github/*` 제외 규칙보다 먼저 매칭됨)
- **서비스별 트리거**:
  - `framey-application/member-service/**` → member-dev (포트 8081)
  - `framey-application/collage-service/**` → collage-dev (포트 8082)
  - `framey-application/archive-service/**` → archive-dev (포트 8083)
- **인프라 트리거**:
  - `framey-infrastructure/swagger-dev/**` → swagger-dev
  - `framey-infrastructure/nginx/**` → nginx
  - `framey-infrastructure/docker/dev/docker-compose-rabbitmq.yml` → RabbitMQ만 (앱 재빌드 없음, 이번에 배포하지 않은 앱의 `/actuator/health` 추가 확인)
  - `framey-infrastructure/docker/dev/docker-compose-redis.yml` → Redis만 (앱 재빌드 없음, member를 이번에 배포하지 않았으면 `/actuator/health` 추가 확인)
  - `framey-infrastructure/docker/dev/**`(rabbitmq·redis compose 제외), `.github/workflows/cd-dev.yml` → 앱 3개 + swagger + nginx (RabbitMQ·Redis 제외)
  - `.github/*`(`gradle-with-retry.sh` 제외), `.claude/*`, `docs/*`, `guide-docs/*`, `claude-review-docs/*`, `CLAUDE.md`, `COMPOUND_ENGINEERING.md`, `README.md`, `.coderabbit.yaml`, `.editorconfig`, `.gitattributes`, `.gitignore`, `.githooks/*`, `framey-infrastructure/docker/local/*`, `framey-infrastructure/docker/test/*`, `framey-infrastructure/scripts/*`, `framey-infrastructure/systemd/*`, `framey-infrastructure/tests/*` → 배포 없음 (문서·루트 설정·호스트 스크립트·systemd·테스트는 이미지에 영향이 없어 재빌드하지 않는다)
  - 어떤 규칙에도 매칭되지 않는 파일 → WARNING 출력 후 **전체 배포**로 처리 (변경 누락 방지)

### 4. 결과 보고
- 재배포 대상 서비스 목록
- 공유 모듈 변경 여부 (변경 시 전체 재배포 경고)
- 배포 후 `/actuator/health` 헬스체크 대상 포트
- RabbitMQ 선행 단계 수행 여부 (`framey-dev` 네트워크 확인 → `DEV_RABBITMQ_*` env 검증 → 컨테이너 실행·healthcheck → 앱 배포)
- Redis 선행 단계 수행 여부 (`DEV_REDIS_PASSWORD` 검증 → 컨테이너 실행·healthcheck·인증 확인, 앱 배포 때마다 수행)
- 주의 사항: `main`은 배포 워크플로우 없음 — `dev` push 시에만 배포됨
