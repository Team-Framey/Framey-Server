# PR #15 검증 보고서

## 기본 정보

- **PR 번호**: 15
- **분석 대상 SHA**: 2411a3bf72e50edfd15cc335bc78e1c081199bf1
- **분석 일시**: 2026-12-10
- **제목**: fix/NO-ISSUE-dockerignore-port-out

## 변경 요약

PR #15는 Docker 이미지 빌드 검증 및 배포 인프라 개선을 담당하는 변경입니다.

### 변경된 파일 (4개)

1. **.dockerignore** (1줄 추가)
   - `!**/src/**/out/` 예외 추가
   - 소스 패키지 out 디렉터리를 Docker 이미지에 포함

2. **.github/workflows/pr-ci.yaml** (53줄 추가, 8줄 삭제)
   - Concurrency 설정 추가 (PR 당 하나의 빌드만 실행)
   - 권한 설정 최소화 (job 단위 세분화)
   - Sonar 조건 개선 (fork PR 감지)
   - Docker 빌드 검증 job 추가 (member/collage/archive 서비스)
   - Sonar task 최적화 (불필요한 testCodeCoverageReport 제거)

3. **.github/workflows/dev-deploy.yaml** (18줄 추가, 8줄 삭제)
   - 주석 개선 및 명확화
   - 권한 설정 추가
   - DEPLOY_SHA 환경변수 도입 (expression 보간 대신)
   - 타임아웃 증가 (30m → 60m)
   - 셸 옵션 강화 (`set -e` → `set -euo pipefail`)

4. **CLAUDE.md** (3줄 추가, 1줄 삭제)
   - PR CI Docker 빌드 검증 설명 추가
   - Dev Deploy DEPLOY_SHA 및 타임아웃 설명 업데이트

## 영향 범위

### 영향받는 영역
- **CI/CD**: PR CI 및 Dev Deploy 워크플로우
- **Docker 빌드**: 3개 서비스(member/collage/archive)의 빌드 프로세스
- **배포**: dev 환경 배포 안정성 개선

### 영향받지 않는 영역
- 비즈니스 로직 (변경 없음)
- 도메인 계층 (변경 없음)
- API 계약 (변경 없음)
- 이벤트 계약 (변경 없음)
- 데이터 모델 (변경 없음)

## 아키텍처 검증

### 1. .dockerignore 검증

**변경 내용**: `!**/src/**/out/` 예외 추가

**근거**:
- .gitignore에 동일한 예외가 있음 (라인 14: `!**/src/**/out/`)
- 프로젝트에 실제 source package가 존재:
  - `framey-application/member-service/src/main/java/framey/member/application/port/out/`
  - `framey-common/framey-messaging/src/main/java/framey/messaging/application/port/out/`
- 아키텍처 규칙: "Infrastructure 구현을 독립적으로 관리" (CLAUDE.md)
  - `infrastructure/event/publisher`, `infrastructure/event/handler` 등 소스 보존 필수
- Dockerfile의 `COPY . .` 명령과 일치

**검증 결과**: ✅ 올바른 변경

---

### 2. pr-ci.yaml 검증

#### 2.1 Concurrency 설정

**변경 내용**:
```yaml
concurrency:
  group: pr-ci-${{ github.event.pull_request.number }}
  cancel-in-progress: true
```

**효과**:
- PR 당 최대 하나의 빌드만 실행
- 새 commit이 이전 실행을 취소
- CI 리소스 절약

**검증 결과**: ✅ 모범 사례 준수

---

#### 2.2 권한 설정

**변경 내용**:
- workflow 레벨: `contents: read`만 (pull-requests, checks 제거)
- build job 레벨: `contents: read, pull-requests: write, checks: write` 추가
- docker-build job: 명시 없음 (상속으로 contents: read만)

**효과**: 최소 권한 원칙(least privilege) 준수

**검증 결과**: ✅ 보안 모범 사례 준수

---

#### 2.3 Docker 빌드 검증 job

**변경 내용**: 새 job 추가 (docker-build)
```yaml
docker-build:
  runs-on: ubuntu-latest
  strategy:
    matrix:
      service: [member, collage, archive]
  steps:
    - docker build -f framey-application/${{ matrix.service }}-service/Dockerfile -t framey-${{ matrix.service }}:ci .
```

**검증**:
- Build context: `.` (repo root)
- Dockerfile 경로: `framey-application/{service}-service/Dockerfile`
- 비교: dev-deploy.yaml의 docker-compose.dev.yaml와 동일
  ```yaml
  build:
    context: ../../..  # repo root
    dockerfile: framey-application/{service}-service/Dockerfile
  ```

**목적 (CLAUDE.md 명시)**:
> Gradle 빌드는 `.dockerignore`를 거치지 않아 `**/out/` 같은 제외 규칙으로 소스(`application/port/out` 등)가 빠지는 문제를 잡지 못하기 때문이다

**검증 결과**: ✅ 필요하고 올바른 검증

---

#### 2.4 Sonar 조건 개선

**변경 내용**:
- 이전: `if: ${{ env.SONAR_TOKEN != '' }}`
- 변경: `if: ${{ github.event.pull_request.head.repo.full_name == github.repository }}`

**효과**: fork PR에서 불필요한 Sonar 실행 차단

**추가 개선**: Sonar 환경변수 필수 확인
```bash
: "${SONAR_TOKEN:?SONAR_TOKEN is required}"
: "${SONAR_PROJECT_KEY:?SONAR_PROJECT_KEY is required}"
```

**검증 결과**: ✅ 올바른 개선

---

#### 2.5 Sonar task 최적화

**변경 내용**:
- 이전: `./gradlew clean build testCodeCoverageReport sonar ...`
- 변경: `./gradlew sonar ...`
- Build는 별도 step에서 실행됨

**원리**: Gradle의 task 의존성에 의해:
- `sonar` task는 `testCodeCoverageReport`에 의존 (build.gradle 라인 182)
- `testCodeCoverageReport`는 `test`에 의존
- 따라서 `./gradlew sonar`를 실행하면 자동으로 필요한 모든 task 실행

**검증 결과**: ✅ 올바른 최적화

---

### 3. dev-deploy.yaml 검증

#### 3.1 DEPLOY_SHA 환경변수

**변경 내용**:
- 이전: `echo "📦 배포 대상 커밋: ${{ github.sha }}"` (스크립트에 직접 보간)
- 변경: `DEPLOY_SHA` 환경변수 → `${DEPLOY_SHA}` (스크립트에서 참조)

**효과**: SSH 접속 시 GitHub Actions expression을 셸에서 직접 평가하지 않음

**보안**: 더 안전한 환경변수 전달 방식

**검증 결과**: ✅ 보안 개선

---

#### 3.2 타임아웃 증가

**변경 내용**:
- command_timeout: 30m → 60m
- job timeout-minutes: 추가 (60분)

**목적**: 대규모 빌드/배포 대응

**영향**: 배포 시간이 초과되는 경우 2배 대기 시간 제공

**검증 결과**: ✅ 필요한 개선

---

#### 3.3 셸 옵션 강화

**변경 내용**: `set -e` → `set -euo pipefail`

**효과**:
- `-u`: undefined variable 접근 시 error (오타 감지)
- `-o pipefail`: 파이프 중 하나의 명령 실패 시 전체 실패

**검증 결과**: ✅ 셸 안정성 개선

---

### 4. CLAUDE.md 업데이트 검증

**변경 내용**:
1. PR CI 섹션에 Docker 빌드 검증 job 설명 추가 (라인 198)
2. Dev Deploy 섹션의 DEPLOY_SHA 및 타임아웃 설명 업데이트 (라인 207)

**검증 결과**: ✅ 문서와 코드 일치

---

## 아키텍처 규칙 준수 확인

### CLAUDE.md 아키텍처 규칙

✅ **도메인 경계**: 변경 없음
✅ **Aggregate 책임**: 변경 없음
✅ **서비스 간 의존성**: 변경 없음
✅ **트랜잭션 경계**: 변경 없음
✅ **API 계약**: 변경 없음
✅ **이벤트 계약**: 변경 없음
✅ **예외 처리**: 변경 없음
✅ **데이터 일관성**: 변경 없음

### Infrastructure 규칙

✅ **패키지 구조**: 변경 없음
✅ **Repository Adapter**: 변경 없음
✅ **HTTP Client**: 변경 없음
✅ **Event Handler**: 변경 없음

### CI/CD 규칙

✅ **PR CI 워크플로우**: 개선 (docker-build job 추가)
✅ **Dev Deploy 워크플로우**: 개선 (안정성 강화)
✅ **권한 설정**: 개선 (최소 권한 원칙)

---

## 발견된 문제

**없음**

---

## 기존 리뷰와의 관계

- **CodeRabbit**: Review limit 도달로 리뷰 불가
- **SonarCloud**: No issues 반환 (status: ok)
- **기존 GitHub Issues**: 연관 없음

---

## 결론

PR #15는 Docker 빌드 검증 및 배포 인프라 개선으로, 모든 변경이 명확한 목적을 가지고 있으며 아키텍처 규칙을 준수합니다.

### 주요 개선 사항

1. **빌드 신뢰성**: Docker 빌드 검증으로 `**/out/` 패턴 오류 조기 발견
2. **배포 안정성**: 타임아웃 증가, 셸 옵션 강화로 안정성 개선
3. **보안**: 최소 권한 원칙, 환경변수 전달 안전성 개선
4. **개발 효율성**: Concurrency 설정으로 불필요한 빌드 취소

---

## 참고

- CLAUDE.md: PR CI 섹션 (라인 195-201), Dev Deploy 섹션 (라인 205-210)
- Dockerfile: framey-application/{service}-service/Dockerfile (3개)
- docker-compose.dev.yaml: build context 및 dockerfile 설정
- build.gradle: Sonar 및 Jacoco 설정
