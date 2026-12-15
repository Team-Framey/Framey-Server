# DEV 인프라 구성

> 작성일: 2026.12.15 <br>
> 작성자: [@young0311](https://github.com/young0311) <br>

## 1. Overview

`dev` 브랜치에 코드가 Push되면(PR 병합 포함), GitHub Actions를 통해 DEV 서버(AWS EC2)에 자동으로 배포됩니다.

변경된 파일 경로를 분석하여 배포 대상 서비스를 식별하고, 필요한 서비스만 다시 빌드하여 기존 컨테이너를 교체하는 방식으로 구성되어 있습니다.

![FRAMEY DEV 인프라 구성](https://github.com/user-attachments/assets/67f07219-ac22-4266-946d-fb761cc00e71)


### 문서·설정 위치

```text
server/
├── .claude/
├── .githooks/
├── .github/
└── docs/
    ├── guide-docs/
    │   ├── common-docs/
    │   └── infrastructure-docs/
    │       └── DEV인프라구성.md
    └── claude-review-docs/
        ├── plans/
        └── solutions/
```

가이드는 `docs/guide-docs`, Compound Plan·Solution은 `docs/claude-review-docs`에 작성합니다. Claude 설정·자동 리뷰 보고서는 `.claude`, Actions는 `.github`, Git Hooks는 `.githooks`에 유지합니다. `CLAUDE.md`와 `COMPOUND_ENGINEERING.md`도 루트에 유지합니다.

### 1-1 전체 흐름

| 단계 | 작업 | 도구 | 내용 |
| --- | --- | --- | --- |
| 1 | Commit | Pre-commit | 변경 모듈 Checkstyle 검증 |
| 2 | Push | Pre-push | Checkstyle, 테스트, ArchUnit 검증 |
| 3 | PR 생성 | GitHub | `dev` 대상 PR 생성 |
| 4 | PR 검증 | PR CI, CodeRabbit | 빌드, 테스트, SonarCloud, Docker 이미지 빌드 검증, AI 코드 리뷰 |
| 5 | 병합 | GitHub | 리뷰와 필수 검증 확인 후 `dev`에 병합 |
| 6 | DEV 배포 | DEV Deploy | 변경된 서비스 빌드, 배포, 상태 검증 |
| 7 | 사후 검토 | Claude Architecture Review | 병합 코드 아키텍처 검토, 보고서 저장, 개선 Issue 생성 |
- Pre-commit/Pre-push가 실패하면 각각 Commit/Push가 중단됩니다.
- PR CI와 CodeRabbit은 각자 독립적으로 동작합니다.
- DEV 배포와 Claude Architecture Review는 병합 후 독립적으로 실행되며, Architecture Review 완료는 배포의 선행 조건이 아닙니다.

#### 관련 파일

| 구분 | 경로 |
| --- | --- |
| PR CI | `.github/workflows/pr-ci.yaml` |
| DEV Deploy | `.github/workflows/dev-deploy.yaml` |
| Claude Architecture Review | `.github/workflows/claude-architecture-review.yaml` |
| 배포 진입 스크립트 (Dispatcher) | `framey-infrastructure/scripts/deploy-dispatch.sh` |
| 배포 실행 스크립트 | `framey-infrastructure/scripts/deploy-dev.sh` |
| 앱 Compose (서비스, Swagger, Nginx) | `framey-infrastructure/docker/dev/docker-compose.dev.yaml` |
| RabbitMQ Compose | `framey-infrastructure/docker/dev/docker-compose.rabbitmq.yml` |
| Nginx 설정 | `framey-infrastructure/nginx/dev/default.conf`, `bootstrap.conf` |
| 통합 Swagger | `framey-infrastructure/swagger-dev/` |
| 인증서 갱신 | `framey-infrastructure/systemd/framey-certbot-renew.{service,timer}` |
| 서비스 Dockerfile | `framey-application/{member,collage,archive}-service/Dockerfile` |
| DEV Profile | `framey-application/*/src/main/resources/application-dev.yaml` |
| Git Hooks / 공통 빌드 설정 | `.githooks/` / `build.gradle` |
| CodeRabbit | `.coderabbit.yaml` |

## 2. DEV 인프라 구성

DEV 애플리케이션과 브로커는 AWS EC2 한 대의 Docker Compose 구성으로 관리합니다. 외부 PostgreSQL의 실제 배치 위치는 DB 접속 설정에서 별도로 확인합니다.

- Member, Collage, Archive는 각각 독립 컨테이너로 실행됩니다.
- 외부 요청은 Nginx를 통해서만 각 서비스로 전달됩니다.

### 2-1 Docker Compose 프로젝트

> Compose 프로젝트는 하나의 Compose 파일(`name:`)로 묶여 함께 관리되는 컨테이너·네트워크 단위입니다.
>

| 프로젝트 | 구성 요소 | 역할 |
| --- | --- | --- |
| `framey-dev` | Member, Collage, Archive, Swagger UI, Nginx | 애플리케이션 실행 및 외부 요청 처리 |
| `framey-dev-rabbitmq` | RabbitMQ | 비동기 메시징 인프라 |
- 두 프로젝트는 별도로 생성한 외부 Docker 네트워크 `framey-dev`를 공유합니다(`external: true`). 덕분에 서로 다른 프로젝트의 컨테이너끼리도 서비스 이름으로 통신할 수 있습니다. (예: 앱 → `rabbitmq:5672`)
- 두 Compose 모두 이 네트워크가 먼저 있어야 기동되므로, 배포 스크립트가 기동 전에 존재 여부를 확인하고 없으면 `docker network create`로 생성합니다.
- RabbitMQ를 분리했기 때문에 앱 배포와 독립적으로 관리됩니다.
- 앱만 배포해도 RabbitMQ는 재생성되지 않고, RabbitMQ만 변경되면 앱 컨테이너는 교체되지 않습니다.
- 앱 컨테이너는 RabbitMQ가 `healthy`가 된 뒤에 배포됩니다.

### 2-2 컨테이너와 접근 범위

| 컨테이너 | 이미지 | 컨테이너 포트 | 호스트 공개 |
| --- | --- | --- | --- |
| `framey-dev-nginx` | `nginx:1.27-alpine` | 80, 443 | `80`, `443` (외부 요청의 유일한 진입점) |
| `framey-dev-member` | `framey-member:dev` (EC2에서 빌드) | 8081 | 공개 안 함 |
| `framey-dev-collage` | `framey-collage:dev` (EC2에서 빌드) | 8082 | 공개 안 함 |
| `framey-dev-archive` | `framey-archive:dev` (EC2에서 빌드) | 8083 | 공개 안 함 |
| `framey-dev-swagger` | `swagger-dev/Dockerfile`로 빌드 (베이스 `swaggerapi/swagger-ui:v5.31.0`) | 8080 | 공개 안 함 |
| `framey-dev-rabbitmq` | `rabbitmq:3-management-alpine` | 5672, 15672 | 관리 UI만 `127.0.0.1:15672` (외부는 SSH 터널), AMQP는 공개 안 함 |
- "공개 안 함"인 컨테이너는 `framey-dev` 네트워크 내부에서만 접근됩니다. (Nginx → 앱·Swagger, 앱 → RabbitMQ)
- PostgreSQL은 Compose 밖에 있어 DB 연결 설정과 네트워크 정책에 따릅니다.
- 실제 외부 접근 가능 여부는 AWS Security Group 등 네트워크 정책에도 좌우됩니다.

### 2-3 서비스 간 연결

| 출발 | 대상 | 방식 |
| --- | --- | --- |
| Client | Nginx | HTTPS (443) |
| Nginx | Member / Collage / Archive / Swagger UI | HTTP (8081 / 8082 / 8083 / 8080) |
| 각 서비스 | RabbitMQ | AMQP (5672) |
| 각 서비스 | 외부 PostgreSQL | JDBC |

## 3. 이미지 빌드와 설정

### 3-1 이미지 빌드

- 이미지는 **EC2 서버에서 직접 빌드**합니다.
    - 배포 대상 커밋의 소스 기준으로 매번 다시 빌드하며 Container Registry는 사용하지 않습니다.
- PR CI는 이미지 빌드 가능 여부만 검증하고, 생성된 이미지를 DEV로 전달하지 않습니다
- DEV 배포에서는 테스트를 실행하지 않습니다. 테스트와 이미지 빌드 검증은 PR CI의 역할입니다.
- Member, Collage, Archive의 Dockerfile은 같은 멀티스테이지 구조입니다.

| 단계 | 이미지 | 역할 |
| --- | --- | --- |
| Build | `eclipse-temurin:21-jdk-alpine` | Gradle `bootJar`로 실행 JAR 생성 |
| Runtime | `eclipse-temurin:21-jre-alpine` | JAR 실행 (`java -jar app.jar`) |

**Build Stage의 JAR만 Runtime Stage로 복사하므로 최종 이미지에는 JDK와 Gradle이 포함되지 않습니다.**

- 빌드 컨텍스트는 프로젝트 루트이며(Compose 기준 `../../..`), Gradle 캐시(`/root/.gradle`)에 캐시 마운트를 적용합니다.
- `.dockerignore`는 `build/`, `out/`, `.git`, `.idea/`, `*.md`, `docs/`, `framey-env/`, `application-local.yaml` 등을 제외합니다. 단 `application/port/out` 같은 소스 패키지가 빠지지 않도록 `!**/src/**/out/` 예외를 둡니다.
- `.dockerignore`, Dockerfile, 소스 패키지 구조를 바꿨다면 PR CI의 Docker Build 결과를 확인해야 합니다.

### 3-2 환경변수

DEV 환경변수는 GitHub Actions가 SSH 세션으로 EC2에 전달하고, 배포 스크립트의 셸 환경에서 Compose `${...}` 치환으로 컨테이너에 주입됩니다. **배포 스크립트는 서버의 별도 애플리케이션 env 파일을 읽지 않습니다.**

| 환경변수 | 용도 |
| --- | --- |
| `SPRING_PROFILES_ACTIVE=dev` | DEV Profile 활성화 |
| `SERVER_PORT` | 서비스별 포트 (8081 / 8082 / 8083) |
| `SERVER_FORWARD_HEADERS_STRATEGY=framework` | Nginx의 `X-Forwarded-*` 헤더 반영 |
| `DEV_DB_URL` / `DEV_DB_USER` / `DEV_DB_PASSWORD` | PostgreSQL 연결 |
| `DEV_RABBITMQ_HOST` / `PORT` / `USER` / `PASSWORD` | RabbitMQ 연결 (host `rabbitmq`, port `5672`) |

GitHub Secrets에 `DEV_DB_*`, `DEV_RABBITMQ_USER/PASSWORD`, `DEV_EC2_HOST/USER/SSH_KEY`를, Variables에 `DEV_RABBITMQ_HOST/PORT`를 등록합니다.

### 3-3 DEV Profile과 DB 스키마 관리

| 설정 항목 | DEV 환경 설정 |
| --- | --- |
| PostgreSQL | `DEV_DB_*` 환경변수 사용 |
| RabbitMQ | `DEV_RABBITMQ_*` 환경변수 사용 |
| 서비스별 Swagger UI | 비활성화 (`springdoc.swagger-ui.enabled: false`), 통합 Swagger에서 조회 |
| Actuator | `health`, `info` 노출 및 Health Probes 활성화 |
| SQL 출력 | 비활성화 (`show-sql: false`) |
| JPA 스키마 관리 | `ddl-auto: validate` |
| DB 마이그레이션 | Flyway 사용 |

#### DB 스키마 검증

- `ddl-auto: validate`는 DEV 전용 설정이 아닌 공통 `application.yaml`에서 관리하며, 모든 Profile에 적용됩니다.
- 애플리케이션 기동 시 Flyway가 서비스별 마이그레이션을 수행한 후 Hibernate가 Entity와 실제 DB 스키마의 일치 여부를 검증합니다.
- 마이그레이션 또는 스키마 검증에 실패하면 애플리케이션이 정상적으로 기동되지 않으며, 배포 과정의 Health Check에서 이를 감지하여 배포를 실패 처리합니다.

#### 마이그레이션 작성 시 주의 사항

- Entity의 변경으로 DB 스키마 수정이 필요한 경우 반드시 새로운 `V{n}__{description}.sql` 마이그레이션 파일을 작성해 주세요.
- Entity 변경 사항과 관련 마이그레이션 파일은 동일한 PR에 포함해 주세요.
- 이미 병합된 마이그레이션 파일은 수정하거나 삭제하지 않습니다.
- 추가적인 스키마 변경은 새로운 버전의 마이그레이션 파일로 관리해 주세요.
- DEV DB에 수동으로 DDL을 적용하지 않습니다.
- PR 생성 전 로컬 및 테스트 환경에서 마이그레이션과 애플리케이션 기동 여부를 확인해 주세요.

> DB 스키마 변경이 필요한 Entity 수정에 마이그레이션 파일이 누락되면 DEV 배포가 실패할 수 있으므로 반드시 함께 확인해 주세요.
>

## 4. 배포 동작 방식

### 4-1 트리거와 동시 실행

| 항목 | 설정 |
| --- | --- |
| 대상 | `dev` 브랜치 Push (PR 병합 포함) |
| 제외 | `.claude/reports/**`만 변경된 Push (보고서 커밋으로 인한 재배포 방지) |
| 동시 실행 그룹 | `dev-deploy`, 진행 중인 배포는 취소하지 않음 (`cancel-in-progress: false`) |
| 제한 시간 | Job 60분, SSH 명령 60분 |

| 동시 배포 제어 | 역할 |
| --- | --- |
| GitHub Actions `concurrency` | 같은 그룹의 워크플로우 동시 실행 제한 |
| EC2 `flock` | 서버 저장소와 배포 상태를 동시에 바꾸는 작업 방지 |
| 마지막 성공 SHA | 이전 성공 배포 이후의 변경분을 기준으로 다음 배포 대상 결정 |

**동시 실행 그룹에서는 대기 중이던 실행이 새 실행으로 대체될 수 있습니다. 그래도 변경 비교가 직전 Push가 아니라 마지막 성공 SHA 기준이라서, 생략된 실행의 변경도 최종 대상 커밋에 남아 있으면 감지됩니다.**

### 4-2 실행 주체

| 주체 | 역할 |
| --- | --- |
| GitHub Actions | `dev` Push 감지, EC2 SSH 접속, 대상 SHA와 환경변수 전달 |
| Dispatcher (`deploy-dispatch.sh`) | 배포 잠금, 저장소 상태 확인, 대상 커밋 검증, Checkout |
| Deploy Script (`deploy-dev.sh`) | 변경 분석, 인프라 준비, 서비스 배포, 상태 검증 |

| 서버 파일 | 경로 |
| --- | --- |
| 프로젝트 저장소 | `/home/ec2-user/Framey-Server` |
| Dispatcher | `/opt/framey/bin/deploy-dispatch.sh` |
| 배포 잠금 / 마지막 성공 SHA | `.git/framey-dev.lock` / `.git/framey-dev-success` |

> 저장소의 `deploy-dispatch.sh`를 수정해도 서버의 `/opt/framey/bin/` 사본은 자동으로 바뀌지 않으므로 서버에서 별도로 갱신해야 합니다.

 반면 `deploy-dev.sh`는 Checkout된 대상 커밋의 것이 실행되므로 해당 커밋의 배포부터 적용됩니다

배포는 항상 Dispatcher를 통해 실행합니다. `deploy-dev.sh`를 직접 실행하면 HEAD와 대상 SHA가 다를 때 차단됩니다.
>

### 4-3 실행 과정

| 단계 | 주체 | 작업 |
| --- | --- | --- |
| 1 | GitHub Actions | `dev` Push 감지, EC2 SSH 접속, `DEPLOY_SHA`와 `DEV_*` 전달 |
| 2 | Dispatcher | SHA 형식 검증 (40자리 소문자 16진수) |
| 3 | Dispatcher | `flock` 배포 잠금 (최대 20분 대기) |
| 4 | Dispatcher | `git fetch`, shallow 저장소면 이력 확장 |
| 5 | Dispatcher | 대상 커밋이 존재하고 `origin/dev` 이력에 포함되는지 확인 |
| 6 | Dispatcher | 대상이 마지막 성공 SHA의 **과거 커밋**이면 Checkout 전에 생략 |
| 7 | Dispatcher | tracked 파일 변경이 있으면 중단 |
| 8 | Dispatcher | 대상 커밋으로 detached HEAD Checkout 후 Deploy Script 실행 |
| 9 | Deploy Script | 마지막 성공 SHA와 대상 SHA 비교, 배포 대상 결정 |
| 10 | Deploy Script | 인프라 준비, 서비스 빌드·교체, 상태 검증 (아래 "실행 순서와 Health Check") |
| 11 | Deploy Script | 모두 통과하면 성공 SHA 기록, 실패하면 로그 출력 |

#### 결과 및 처리

| 결과 | 처리 |
| --- | --- |
| 정상 배포 | 마지막 성공 SHA 갱신 |
| 마지막 성공 SHA보다 과거 커밋 | Checkout 전에 생략 |
| 유효하지 않은 SHA / `origin/dev`에 없는 커밋 | 중단 |
| tracked 파일 변경 감지 | 중단 |
| 잠금 대기 시간 초과 | 중단 |
| 빌드, 컨테이너, Health, OpenAPI 검증 실패 | 실패 로그 출력, 성공 SHA 유지 |

## 5. 변경 감지 및 선택적 배포

- 변경된 경로를 분석해 필요한 서비스와 인프라만 배포합니다.
- 비교 기준은 직전 Push가 아니라 마지막 성공 배포의 SHA(`.git/framey-dev-success`)와 대상 SHA의 `git diff --name-only`입니다.

### 5-1 변경 경로별 배포 대상

| 변경 경로 | 배포 대상 |
| --- | --- |
| `framey-application/{member,collage,archive}-service/*` | 해당 서비스 |
| `framey-common/checkstyle/*` | 배포 없음 |
| `framey-common/*`, `framey-monitoring/*` | Member, Collage, Archive |
| 루트 `build.gradle`, `settings.gradle`, `gradle.properties`, `gradle/*`, `gradlew`, `gradlew.bat`, `.dockerignore` | Member, Collage, Archive |
| `framey-infrastructure/swagger-dev/*` | Swagger |
| `framey-infrastructure/nginx/*` | Nginx |
| `framey-infrastructure/docker/dev/docker-compose.rabbitmq.yml` | RabbitMQ |
| `framey-infrastructure/docker/dev/*` (RabbitMQ Compose 제외), `framey-infrastructure/scripts/*`, `framey-infrastructure/systemd/*`, `.github/workflows/dev-deploy.yaml` | Member, Collage, Archive, Swagger, Nginx |
| `.github/*`(DEV Deploy 제외), `.claude/*`, `docs/*`(가이드·Compound 기록·이미지 전체), `CLAUDE.md`, `COMPOUND_ENGINEERING.md`, `README.md`, `.coderabbit.yaml`, `.gitattributes`, `.gitignore`, `.githooks/*`, `framey-infrastructure/docker/local/*`, `framey-infrastructure/docker/test/*` | 배포 없음 |
| 위 규칙에 없는 파일 | 경고 출력, 배포 대상 아님 |
- 규칙은 `deploy-dev.sh`의 `case` 분기에서 **위에서부터 순서대로** 매칭되며 처음 맞는 규칙이 적용됩니다.
- 예외 규칙은 일반 규칙보다 위에 있어야 합니다. `framey-common/checkstyle/*`는 `framey-common/*`보다, RabbitMQ Compose는 `docker/dev/*`보다 먼저 와야 하므로 순서를 바꾸지 않습니다.
- 새 서비스, 공통 모듈, 인프라 디렉터리를 추가하면 `deploy-dev.sh`에 규칙도 함께 추가합니다. 누락하면 변경해도 경고만 출력되고 배포되지 않습니다.
- 두 커밋의 최종 파일 상태만 비교하므로, 중간 커밋에서 바뀌었다가 되돌려진 변경은 감지하지 못합니다. 이전 배포가 실패해도 그 변경이 대상에 남아 있으면 다음 배포에서 다시 감지됩니다.
- 성공 SHA는 임시 파일에 쓴 뒤 `mv`로 교체합니다.
- `case`의 `docs/*`는 `/`를 포함한 전체 경로에 매칭되므로 `docs/guide-docs/**`, `docs/claude-review-docs/**`, 문서 이미지도 배포 제외입니다. 이동 커밋은 `--no-renames` diff에서 이전 경로의 삭제도 나오므로 스크립트의 이전 루트 `guide-docs/*`, `claude-review-docs/*` 제외 규칙도 호환용으로 유지합니다.
- 문서만 변경해도 DEV workflow 자체는 실행될 수 있지만 배포 스크립트에서 컨테이너 빌드·교체 없이 성공 SHA만 갱신합니다. 단 최초 배포·상태 SHA 유실·`FORCE_FULL=true`·비선형 이력은 전체 배포 조건이 우선합니다.
- 이번 경로 정리의 `.dockerignore` 변경은 공통 빌드 설정 변경이므로 앱 3개 배포 대상입니다. 이후 `docs/` 내부 문서·이미지만 변경하면 배포 제외됩니다.

### 5-2 전체 배포 조건

Member, Collage, Archive, Swagger, Nginx, RabbitMQ를 모두 배포하는 경우

- `FORCE_FULL=true`로 실행한 경우
- 마지막 성공 SHA 기록이 없거나 해당 커밋을 확인할 수 없는 경우
- Git 이력이 분기되어 정상 비교가 어려운 경우

### 5-3 배포 방식

```bash
docker compose -f docker-compose.dev.yaml build <선택된 서비스>
docker compose -f docker-compose.dev.yaml up -d --no-build --no-deps <선택된 서비스>
```

- 이미지 태그는 `framey-member:dev`처럼 고정 태그입니다.
    - 새로 빌드하면 태그가 새 이미지를 가리키고, 이전 이미지는 롤백용으로 보관하지 않습니다.
- 교체 중에는 해당 서비스 요청 처리가 잠시 끊길 수 있습니다. **현재 Dev에는 Blue/Green 같은 무중단 배포는 적용되어 있지 않습니다.**

## 6. 실행 순서와 Health Check

**네트워크와 RabbitMQ를 먼저 준비한 뒤 서비스를 배포하고, 배포 후 컨테이너 상태, 외부 HTTPS, OpenAPI를 검증합니다.**

| 단계 | 작업 | 내용 |
| --- | --- | --- |
| 1 | 네트워크 확인 | `framey-dev` 확인, 없으면 생성 |
| 2 | Compose 설정 검증 | 앱 Compose(앱 배포 시), RabbitMQ Compose(RabbitMQ 또는 앱 배포 시)에 `config --quiet` |
| 3 | 환경변수 검증 | RabbitMQ 4개, 앱 배포 시 DB 3개. 비어 있으면 즉시 실패 |
| 4 | RabbitMQ 기동 | 변경됐거나 꺼져 있으면 `up -d` |
| 5 | RabbitMQ Health | `healthy` 폴링 (5초 간격, 최대 40회) |
| 6 | RabbitMQ 계정 검증 | `rabbitmqctl authenticate_user` |
| 7 | 앱·Swagger 배포 | 이미지 빌드 후 `up -d --no-build --no-deps` |
| 8 | 앱 Health | 컨테이너 안에서 `/actuator/health`가 `"status":"UP"` (5초 간격, 최대 40회) |
| 9 | Nginx 설정 검증·재생성 | Nginx 변경 시 임시 컨테이너에서 `nginx -t` 통과 후 `--force-recreate` |
| 10 | 컨테이너 실행 확인 | Nginx, Swagger가 꺼져 있으면 즉시 실패 |
| 11 | Nginx Reload | 컨테이너 내부 `nginx -t` 후 reload |
| 12 | Nginx·Swagger Health | Nginx `/health` 단일 확인, Swagger `:8080/` 3초 간격 최대 20회 재시도 |
| 13 | 외부 HTTPS 검증 | `https://dev-swagger.framey.kr/` (5초 간격, 최대 12회 재시도) |
| 14 | OpenAPI 검증 | 서비스별 OpenAPI JSON 구조와 `servers` URL |
| 15 | RabbitMQ 연동 확인 | RabbitMQ 변경 시, 이번에 교체하지 않은 앱의 Health 추가 확인 |
| 16 | 성공 SHA 기록 | 필요한 검증이 모두 통과한 경우에만 |
- 단계 2~6은 RabbitMQ 변경 때만이 아니라 **앱·Swagger·Nginx 배포 때도 매번** 실행됩니다.
    - 앱이 뜨기 전에 브로커 상태와 계정을 보장하기 위해서 매번 실행됩니다.
- 단계 10~14는 앱·Swagger·Nginx 중 하나라도 배포 대상이면 실행됩니다.
- 단계 9의 재생성만 Nginx가 변경됐을 때입니다.
- **RabbitMQ만 변경된 배포**는 10~14를 건너뛰고 15에서 기존 앱의 Health만 확인합니다. * 앱 컨테이너는 교체하지 않습니다.
- Member, Collage, Archive 사이에는 기동 순서를 두지 않습니다.
- OpenAPI 검증은 `openapi` 값, `paths`가 객체인지, 선언된 `servers` URL이 `/` 또는 `https://dev-swagger.framey.kr`인지 확인합니다. `paths`가 비어 있어도 통과하며 `servers` 존재 자체를 필수로 요구하지 않으므로 API 구현·기능 검증을 대신하지 않습니다.
- 단일 서비스 변경이면 해당 서비스만, Nginx나 Swagger 변경이면 3개 전부 검증합니다.

### 6-1 컨테이너 Health Check (Compose 정의)

**Compose 기준이며 스크립트의 별도 확인·재시도 정책과는 구분됩니다.**

| 컨테이너 | 대상 | 주기 | 재시도 | 초기 유예 |
| --- | --- | --- | --- | --- |
| Member, Collage, Archive | `/actuator/health` | 15초 | 10회 | 40초 |
| Swagger | `:8080/` | 15초 | 10회 | 20초 |
| Nginx | `/health` | 15초 | 10회 | 10초 |
| RabbitMQ | 브로커 실행 및 포트 연결 | 10초 | 5회 | 30초 |
- Compose에는 `depends_on`의 `service_healthy`가 있지만 선택적 배포는 `--no-deps`를 쓰므로, 실제 순서와 검증은 스크립트가 직접 관리합니다.
- Health와 OpenAPI 검증은 기동과 접근 가능 여부만 확인하며 비즈니스 기능 정상 동작을 보장하지 않습니다.

## 7. Nginx

### 7-1 Nginx 역할

`dev-swagger.framey.kr`로 각 서비스 API와 통합 Swagger UI를 제공하는 리버스 프록시로 사용하고 있습니다.

### 7-2 서비스별 라우팅

대상은 Compose 서비스 이름(`member-dev`, `collage-dev`, `archive-dev`, `swagger-dev`)으로 지정합니다.

| 요청 경로 | 처리 대상 |
| --- | --- |
| `/` | 통합 Swagger UI (`swagger-dev:8080`) |
| `/api/v1/members`, `/api/v1/members/**` | Member (`member-dev:8081`) |
| `/api/v1/collages`, `/api/v1/collages/**` | Collage (`collage-dev:8082`) |
| `/api/v1/archives`, `/api/v1/archives/**` | Archive (`archive-dev:8083`) |
| `/api-docs/{member,collage,archive}` | 각 서비스의 `/v3/api-docs` |
| `/health` | Nginx 상태 확인 (HTTP, HTTPS 모두) |

### 7-3 HTTP 및 HTTPS 처리

| 구분 | 처리 |
| --- | --- |
| HTTP (80) | ACME Challenge, `/health` 처리. 그 외는 HTTPS로 301 Redirect |
| HTTPS (443) | TLS 종료 후 경로별 프록시, `X-Forwarded-*` 설정 |
| 인증서 | Let's Encrypt, `/etc/letsencrypt` 읽기 전용 마운트 |

### 7-4 Nginx 설정 파일

| 설정 파일 | 역할 |
| --- | --- |
| `default.conf` | HTTPS와 서비스별 프록시. 인증서 파일이 있어야 기동 가능 |
| `bootstrap.conf` | 인증서가 없는 초기 환경용 HTTP 전용 설정 |

### 7-5 Nginx 설정 변경 및 반영

설정 변경 시 `--force-recreate`를 사용하는 이유는,`default.conf`는 단일 파일 bind mount라, Git Checkout으로 inode가 바뀌면 기존 컨테이너가 이전 파일을 계속 참조할 수 있습니다.

그래서 reload 대신 컨테이너를 재생성하며, 재생성 전에 임시 컨테이너(`framey-dev` 네트워크, 인증서 읽기 전용 마운트)에서 `nginx -t`를 먼저 통과시킵니다.

실패하면 기존 컨테이너는 그대로 두고 배포를 중단합니다.

### 7-6 SSL 인증서 갱신 및 관리

인증서 갱신은 호스트 certbot과 systemd Timer가 담당합니다.

| 항목 | 설정 |
| --- | --- |
| 확인 주기 | 매일 00시, 12시 + 부팅 10분 후 (무작위 지연 최대 1시간, 놓친 실행 보완) |
| 갱신 | `certbot renew --webroot -w /var/www/certbot` (실제 갱신은 만료 30일 전부터) |
| 반영 | deploy-hook으로 `docker exec framey-dev-nginx nginx -s reload` |
| 최초 인증서 발급, Timer 설치 | 수동 |

> 저장소의 systemd 파일(`framey-certbot-renew.{service,timer}`)을 수정해도 서버에 설치된 사본은 자동으로 바뀌지 않습니다.
>

## 8. RabbitMQ

### 8-1 RabbitMQ 구성

서비스 간 비동기 이벤트용 브로커이며, 앱과 별도 Compose 프로젝트(`framey-dev-rabbitmq`)로 운영합니다.

| 항목 | 설정 |
| --- | --- |
| 컨테이너 / 호스트명 | `framey-dev-rabbitmq` / `rabbitmq` |
| 이미지 / 데이터 볼륨 키 | `rabbitmq:3-management-alpine` / `framey-rabbitmq-data` |
| AMQP 5672 | 호스트에 공개하지 않음 (`DEV_RABBITMQ_HOST=rabbitmq`로 내부 접속) |
| 관리 UI 15672 | `127.0.0.1`에만 바인딩 |

### 8-2 데이터 볼륨 및 계정 관리

#### 데이터 볼륨

- 볼륨을 유지하면 컨테이너를 재생성해도 브로커 데이터가 유지됩니다. `framey-rabbitmq-data`는 Compose 볼륨 키이며, 별도 `name:`이 없으므로 실제 Docker 볼륨 이름은 기본적으로 `framey-dev-rabbitmq_framey-rabbitmq-data`입니다. 삭제·백업 작업 전에 `docker volume ls`로 확인합니다.
- 메시지의 보존 여부는 큐의 내구성 및 메시지 영속성 설정에 따라 달라집니다.

#### 계정 관리

- `RABBITMQ_DEFAULT_USER/PASS`는 볼륨이 비어 있는 **최초 기동 시에만** 적용되며, 이후 환경변수를 변경해도 기존 계정 정보는 갱신되지 않습니다.
- 배포 시 `rabbitmqctl authenticate_user`로 계정 정보를 검증하며, 일치하지 않으면 애플리케이션 컨테이너 재생성 전에 배포가 중단됩니다.

> 볼륨을 삭제하면 브로커 설정과 저장된 메시지가 사라집니다. DEV 환경에서도 임의로 삭제하지 않습니다.
>

### 8-3 계정 변경 절차

RabbitMQ 계정 정보는 특별한 사유가 없는 한 기존 설정을 유지하며, 변경이 필요한 경우 다음 절차를 따릅니다.

1. 볼륨을 유지한 상태에서 브로커 계정 정보를 변경합니다. 신규 계정을 생성하는 경우 `add_user`, `set_permissions`를 사용합니다.

    비밀번호를 명령줄에 직접 쓰면 셸 history와 프로세스 목록에 남을 수 있으므로 `read -s`로 입력받아 환경변수로 전달하고, 끝나면 변수를 지웁니다.

    ```bash
    read -rsp 'New RabbitMQ password: ' NEW_RABBITMQ_PASSWORD; echo
    docker exec -e NEW_RABBITMQ_PASSWORD="$NEW_RABBITMQ_PASSWORD" framey-dev-rabbitmq \
      sh -c 'rabbitmqctl change_password <user> "$NEW_RABBITMQ_PASSWORD"'
    unset NEW_RABBITMQ_PASSWORD
    ```

    `<user>`는 실제 사용자 이름으로 바꿉니다. 비밀번호를 `echo`나 명령 인자로 직접 입력하지 않습니다. `add_user`도 같은 방식으로 입력받습니다.

2. GitHub Secrets의 RabbitMQ 계정 정보를 변경합니다.
3. 아래 수동 배포 절차로 새 환경변수를 export한 뒤 `FORCE_FULL=true`로 전체 배포를 수행합니다. 현재 DEV workflow에는 `workflow_dispatch`나 `FORCE_FULL` 입력이 없으므로 단순 재실행만으로 전체 배포가 보장되지는 않습니다.
4. 각 서비스의 RabbitMQ 연결 상태를 확인합니다.

수동 전체 배포는 서버 저장소 루트에서 아래 형태로 Dispatcher를 호출합니다. 같은 셸에 `DEV_DB_URL`, `DEV_DB_USER`, `DEV_DB_PASSWORD`, `DEV_RABBITMQ_HOST`, `DEV_RABBITMQ_PORT`, `DEV_RABBITMQ_USER`, `DEV_RABBITMQ_PASSWORD`를 먼저 새 값으로 export해야 합니다. GitHub Secrets를 바꿔도 수동 SSH 세션에는 자동 주입되지 않습니다.

```bash
git fetch origin dev
FORCE_FULL=true /opt/framey/bin/deploy-dispatch.sh "$(git rev-parse origin/dev)"
```

`git fetch origin dev`를 먼저 실행해 로컬의 `origin/dev`를 최신으로 맞춥니다. 실패한 배포를 되돌린 커밋이 원격에만 있으면, 갱신 없이 `git rev-parse`는 이전 SHA를 읽어 실패한 버전을 다시 배포할 수 있습니다.

대상은 `origin/dev` 이력에 속한 40자리 SHA여야 합니다. 이 명령은 실제 컨테이너를 재생성하므로 상태·접속 값을 확인한 뒤 실행합니다. Dispatcher는 과거 성공 SHA보다 오래된 커밋을 checkout 전에 거절하므로 `FORCE_FULL=true`를 과거 버전 롤백 수단으로 쓰지 않습니다. 동일 성공 SHA를 다시 전체 배포하는 용도로는 사용할 수 있습니다.

#### 계정 변경 시 주의 사항

일부 서비스만 재배포하면 나머지 서비스는 이전 자격 증명으로 연결을 시도합니다. 브로커의 계정 검증만으로는 이러한 불일치를 감지할 수 없습니다.

> RabbitMQ 계정 정보를 변경한 경우 반드시 전체 배포를 수행하여 모든 서비스의 환경변수를 갱신해야 합니다.
>

## 9. 통합 Swagger

### 9-1 통합 Swagger 구성

DEV에서는 서비스별 Swagger UI를 끄고, 별도 Swagger UI 컨테이너가 Nginx를 통해 각 서비스의 OpenAPI를 조회합니다.

접속 주소는 `https://dev-swagger.framey.kr/`입니다.

| 서비스 | 조회 경로 | Nginx 전달 대상 |
| --- | --- | --- |
| Member | `/api-docs/member` | `member-dev:8081/v3/api-docs` |
| Collage | `/api-docs/collage` | `collage-dev:8082/v3/api-docs` |
| Archive | `/api-docs/archive` | `archive-dev:8083/v3/api-docs` |

### 9-2 Swagger 설정 및 변경

**설정은 `framey-infrastructure/swagger-dev/swagger-config.json`에 있습니다.**

**서비스를 추가하거나 변경할 때 확인해야할 부분**

- `swagger-config.json`의 `urls`
- Nginx 라우팅
- 서비스 이름·포트
- OpenAPI `servers` URL

## 10. 배포 실패 처리 및 복구

### 10-1 배포 실패 처리

오류가 발생하면 스크립트가 대상 SHA, 종료 코드, `docker compose ps -a`, 앱·RabbitMQ 최근 로그를 출력하고 중단됩니다.

- 실패하면 성공 SHA를 갱신하지 않으므로 다음 배포가 기존 성공 SHA와 새 대상 SHA의 누적 diff로 대상을 다시 계산합니다.
- **자동 롤백은 없습니다.** 일부 컨테이너가 교체된 뒤 실패하면 교체된 컨테이너가 그대로 남습니다.
- **성공 SHA가 유지되어도 실제 컨테이너 상태가 이전 성공 배포와 같다는 뜻은 아닙니다.**

### 10-2 배포 실패 시 복구

실패한 배포의 변경이 이후 Git에서 되돌려졌다면 선택적 배포만으로는 복구되지 않을 수 있습니다.

컨테이너 상태를 확인하고 필요하면 `FORCE_FULL=true`로 전체 배포합니다.

## 11. PR 워크플로우

### 11-1 PR 워크플로우 실행 조건

`dev` 대상 PR에서 PR CI와 CodeRabbit이 각각 독립적으로 동작합니다.

| 워크플로우 | 실행 조건 | 역할 |
| --- | --- | --- |
| PR CI | `dev` 대상 PR의 `opened`, `synchronize`, `reopened` | 빌드, 테스트, 정적 분석, Docker 이미지 빌드 검증 |
| CodeRabbit | `dev`, `main` 대상 PR | AI 코드 리뷰 (한국어, `chill` 프로필, 변경분 증분 리뷰) |
- 같은 PR에서 새 PR CI가 시작되면 이전 실행은 취소됩니다.
- **`main` 대상 PR에는 PR CI가 실행되지 않습니다.**

### 11-2 PR CI Job 구성

| Job | 내용 | 제한 |
| --- | --- | --- |
| `build` | Temurin 21, PostgreSQL 16·RabbitMQ 서비스 컨테이너로 `./gradlew clean build testCodeCoverageReport --no-daemon`. Checkstyle(`maxWarnings=0`), JUnit, ArchUnit, JaCoCo 포함. 이후 SonarCloud, 테스트 결과 PR 코멘트 | 30분 |
| `docker-build` | Member, Collage, Archive를 Matrix로 `docker build -f framey-application/{서비스}-service/Dockerfile .` (`fail-fast: false`, Push·배포 없음) | 30분 |

#### 통합 테스트

- 통합 테스트의 접속 정보(`TEST_DB_*`, `TEST_RABBITMQ_*`)는 Job env에 있으며 서비스 컨테이너 계정과 일치해야 합니다.

#### SonarCloud

- SonarCloud는 `./gradlew sonar -Dsonar.qualitygate.wait=true`로 Quality Gate를 기다리며 통과하지 못하면 실패합니다.
- 커버리지는 통합 JaCoCo XML을 사용합니다.
- Fork PR은 Sonar와 테스트 결과 코멘트를 생략하고 빌드·테스트만 수행합니다.

#### Docker Build

- Docker Build는 DEV 배포와 같은 Dockerfile·컨텍스트로 검증합니다.
- Gradle 빌드가 성공해도 `.dockerignore`의 `out/` 규칙이 `application/port/out` 소스까지 제외하면 이미지 빌드는 실패할 수 있으며, 이를 배포 전에 확인하기 위한 Job입니다.

### 11-3 PR 병합 조건

- **병합 가능 여부는 GitHub Ruleset과 Required Status Checks 설정이 결정합니다.**
- 필수로 지정되지 않은 검증은 실패해도 병합이 자동 차단되지 않으므로, 필수 승인 인원과 검증 목록, Bypass 권한은 저장소 Ruleset에서 확인해야 합니다
- **AI 리뷰(CodeRabbit)는 참고 자료이며 테스트와 품질 검증을 대체하지 않습니다.**

### 11-4 PR 병합 이후

PR이 병합되면 DEV Deploy와 Claude Architecture Review가 독립적으로 실행됩니다.

- Architecture Review는 병합 커밋 기준으로 검토해 `.claude/reports/pr-N-review.md`에 기록하고 필요하면 GitHub Issue를 생성합니다.
- 보고서는 `framey-report-bot`이 `dev`에 직접 커밋합니다.
- `.claude/reports/**`만 바뀐 커밋은 배포를 트리거하지 않습니다.

### 11-5 Compound Engineering 기록 경로

Claude Issue 해결 PR의 Plan·Solution은 `docs/claude-review-docs/plans`, `docs/claude-review-docs/solutions`에 둡니다. `.github/workflows/claude-compound.yaml`의 프롬프트·생성 경로·커밋 allowlist와 `.github/scripts/verify-compound.sh`의 검사 경로도 이 위치를 사용합니다. PR 템플릿·Compound 스킬·`COMPOUND_ENGINEERING.md`를 같은 기준으로 유지합니다. 자동 Architecture Review 보고서인 `.claude/reports/pr-N-review.md`는 이동 대상이 아닙니다. Compound workflow는 base 브랜치의 규칙·검증 스크립트를 읽으므로 경로 변경이 dev에 병합되기 전에는 이전 기준이 적용될 수 있습니다. 경로 변경 병합 후 자동 기록·배지 검증을 다시 확인합니다.

## 12. 배포 문제 발생 시 확인 사항 (참고)

| 증상 | 확인 사항 |
| --- | --- |
| 배포가 환경변수 검증 단계에서 중단 | GitHub Secrets/Variables의 `DEV_DB_*`, `DEV_RABBITMQ_*` 등록 여부 |
| 앱 기동 후 Health 실패 | 해당 서비스 로그, Flyway `V{n}` 누락 또는 `validate` 실패 여부 |
| RabbitMQ 계정 검증 실패 | 볼륨의 기존 계정과 `DEV_RABBITMQ_USER/PASSWORD` 불일치 → 계정 변경 절차 수행 |
| Nginx 변경 후 배포 중단 | `nginx -t` 실패 → `default.conf` 문법, 인증서 경로 확인 |
| 변경했는데 배포가 안 됨 | 경로가 "배포 없음" 규칙이거나 매핑되지 않은 경로 (경고 로그 확인) |
| Dispatcher 수정이 반영 안 됨 | 서버 `/opt/framey/bin/deploy-dispatch.sh` 사본 갱신 여부 |
| "tracked 변경"으로 중단 | EC2 저장소의 tracked 파일을 수정했는지 확인 |
| 이미 배포된 커밋이라 생략됨 | 정상 동작. 강제로 배포하려면 `FORCE_FULL=true` |
