# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Summary
**framey** is a photo collage platform API built with Spring Boot 4, PostgreSQL. This API helps users easily capture and express the moments they wish to preserve by allowing them to select photos and a theme, from which it then generates a random collage.

## Essential Commands

### Build
- `./gradlew build` — 전체 모듈 빌드 (컴파일 + Checkstyle + 테스트)
- `./gradlew :framey-application:member-service:build` — 특정 서비스만 빌드

### Run
- `./gradlew :framey-application:member-service:bootRun` — member-service 실행
- `./gradlew :framey-application:collage-service:bootRun` — collage-service 실행
- `./gradlew :framey-application:archive-service:bootRun` — archive-service 실행

### Test
- `./gradlew test` — 전체 테스트 (JUnit 5)
- `./gradlew :framey-application:member-service:test` — 특정 모듈 테스트
- `./gradlew :framey-application:member-service:test --tests "ClassName"` — 단일 테스트 클래스
- `@SpringBootTest`(contextLoads 등)는 실제 PostgreSQL·RabbitMQ가 필요하다(member는 Redis도 필요하다) — `application-test.yaml`은 `TEST_DB_URL`/`TEST_DB_USER`/`TEST_DB_PASSWORD`와 `TEST_RABBITMQ_HOST`/`PORT`/`USER`/`PASSWORD`, `TEST_REDIS_HOST`/`PORT`/`PASSWORD`, `TEST_INTERNAL_API_SECRET`, `TEST_JWT_PUBLIC_KEY`/`PRIVATE_KEY`를 기본값 없이 env로만 받는다(JWT 키는 없으면 `build.gradle`이 실행마다 새로 만든다. 테스트 Redis는 `localhost:6380`)(yaml에 계정 값을 두지 않는다). **Gradle 실행(`./gradlew test` 등)은 루트 `build.gradle`의 `Test` 태스크가 이 env를 주입**하며, 외부 env가 있으면 그 값이 우선하고 없으면 로컬 테스트 인프라 기본값(`docker/test/docker-compose-test.yml`: DB `localhost:5434/framey_test`, RabbitMQ `localhost:5673`, 계정 `test`/`test12345`)을 쓴다. CI는 서비스 컨테이너 값을 job env로 주입한다. **IDE에서 Gradle을 거치지 않고 직접 실행하면** 주입이 없어 placeholder 해석 실패로 컨텍스트 로딩이 깨지므로 실행 구성에 같은 env를 지정한다. 인프라 컨테이너(5434/5673/6380)는 미리 떠 있어야 한다. 도메인 단위 테스트(MemberTest 등)는 DB·RabbitMQ 없이 동작한다.

### Code Style
- `./gradlew check` — Checkstyle 포함 전체 검증 (naver-checkstyle 규칙, violation 0건 요구)
- Checkstyle 리포트: 각 모듈 `build/reports/checkstyle/` 하위에 생성

### Local Infrastructure (Docker)
- `docker compose -f framey-infrastructure/docker/local/docker-compose-local.yml --env-file framey-env/database/framey-db-local.env up -d` — 로컬 인프라 기동 (PostgreSQL 16 host 5433→5432, RabbitMQ AMQP 5672 / 관리 UI 15672). compose 옆에 `.env`가 없으므로 `--env-file`을 생략하면 `${LOCAL_*}`가 빈 값으로 치환된다.
- `docker compose -f framey-infrastructure/docker/test/docker-compose-test.yml --env-file framey-env/database/framey-db-test.env up -d` — 테스트용 인프라 (PostgreSQL 5434, RabbitMQ AMQP 5673 / 관리 UI 15673, Redis 6380, 모두 `127.0.0.1` 바인딩 — local과 포트가 겹치지 않는다)
- `docker compose -f framey-infrastructure/docker/local/docker-compose-local.yml --env-file framey-env/database/framey-db-local.env down` — 종료 (`-v`는 볼륨까지 삭제). `--env-file`을 생략해도 종료되지만 값이 비어 있다는 경고가 나온다.
- **env 키**: `LOCAL_RABBITMQ_USER`/`LOCAL_RABBITMQ_PASSWORD`, `TEST_RABBITMQ_USER`/`TEST_RABBITMQ_PASSWORD`, `LOCAL_REDIS_PASSWORD`, `TEST_REDIS_PASSWORD` — Redis 컨테이너(local 6379, test 6380) 비밀번호가 없으면 Redis 컨테이너가 기동하지 않고, 앱은 필수 env 누락이나 연결 오류로 실패한다 (`framey-env/`는 gitignore 대상이라 값은 팀 내부 공유). 앱 실행 env 파일(`{service}-local.env`)에는 `LOCAL_RABBITMQ_HOST`/`PORT`/`USER`/`PASSWORD`, `LOCAL_INTERNAL_API_SECRET`, `LOCAL_JWT_PUBLIC_KEY`가 필요하고 member는 `LOCAL_JWT_PRIVATE_KEY`(공개키와 한 쌍)와 `LOCAL_REDIS_HOST`/`PORT`/`PASSWORD`도 필요하다(키 목록은 `framey-env/local.env.example`).
- **RabbitMQ 계정 주의**: `RABBITMQ_DEFAULT_USER/PASS`는 볼륨이 비어 있는 **첫 기동에만** 적용된다. env를 나중에 바꾸거나 추가했다면 `down -v` 후 재기동해야 반영된다(`Not_Authorized`/`ACCESS_REFUSED`의 가장 흔한 원인).

### Git Hooks (`.githooks/`)
- 설정 자동화: Gradle `installGitHooks` 태스크가 `core.hooksPath=.githooks`를 설정한다 (모든 모듈 `compileJava` 전에 실행, `.git` 없으면 건너뜀). 수동: `./gradlew installGitHooks` 또는 `git config core.hooksPath .githooks`
- `pre-commit`: 커밋 직전의 빠른 정적 검사 — Checkstyle과 `//` 주석 문체 경고(커밋은 막지 않음)만 실행하며 테스트·인프라 기동은 하지 않는다. staged `.java`가 속한 모듈만 검사하고(`src/main/java`는 `checkstyleMain`, `src/test/java`는 `checkstyleTest`) 모듈 Gradle 경로는 파일 경로에서 계산하므로 신규 모듈도 훅 수정이 필요 없다. `framey-common/checkstyle/*`·`build.gradle`(루트·모듈)·`settings.gradle`·`gradle.properties`가 staged면 전체 모듈을 검사한다. staged 목록 조회 실패는 검사 생략이 아니라 커밋 중단이다. bash 3.2(macOS 기본)에서도 동작하도록 `mapfile`/`declare -A` 미사용
- `pre-push`: push 직전의 전체 검증(Checkstyle + 테스트 + ArchUnit, 테스트 인프라 확인·기동 포함). `dev`/`main` push 시 `./gradlew clean check` 전체 검증, 기타 브랜치는 `check`. `TEST_INFRA_MODE`로 분기한다 — `local`(기본)은 `docker/test/docker-compose-test.yml`로 테스트 DB(localhost:5434)·RabbitMQ(localhost:5673)·Redis(localhost:6380)를 자동 기동(`--wait`)하고 `TEST_DB_*`·`TEST_RABBITMQ_*`·`TEST_REDIS_*` 기본값을 주입한다(Docker 실행 필요, 이때 `TEST_DB_URL`은 `jdbc:postgresql://127.0.0.1:5434/${TEST_DB_NAME}`과 일치해야 하며 `TEST_DB_NAME` 기본값은 `framey_test` — URL만 바꾸면 주소 불일치로 중단). 외부 인프라를 쓰려면 `TEST_INFRA_MODE=external`과 함께 `TEST_DB_URL`/`TEST_DB_USER`/`TEST_DB_PASSWORD`/`TEST_RABBITMQ_HOST`/`TEST_RABBITMQ_PORT`/`TEST_RABBITMQ_USER`/`TEST_RABBITMQ_PASSWORD`/`TEST_REDIS_HOST`/`TEST_REDIS_PORT`/`TEST_REDIS_PASSWORD`를 모두 지정한다 — local 기본값에서 `TEST_DB_URL`만 바꾸면 주소 불일치로 중단된다.
- 우회: `git commit --no-verify` / `git push --no-verify` (긴급 시에만)


## Tech Foundation
- **Language/Runtime**: Java 21 (Gradle toolchain, Temurin 21 in CI)
- **Framework**: Spring Boot 4.1.0  (BOM managed via `io.spring.dependency-management`)
- **Build**: Gradle 멀티 모듈 (`settings.gradle` 참고), Spring Boot plugin은 `framey-application/*` 서비스에만 적용
- **DB**: PostgreSQL (각 서비스 `runtimeOnly 'org.postgresql:postgresql'`)
- **Messaging**: RabbitMQ 3 (각 서비스 `implementation 'org.springframework.boot:spring-boot-starter-amqp'`). 접속 정보는 프로필별 `spring.rabbitmq.*`를 env로 주입한다 — local `LOCAL_RABBITMQ_HOST/PORT/USER/PASSWORD`, test `TEST_RABBITMQ_HOST/PORT/USER/PASSWORD`(기본 localhost:5673, 기본값은 yaml이 아니라 루트 `build.gradle`의 `Test` 태스크가 주입), dev `DEV_RABBITMQ_HOST/PORT/USER/PASSWORD`. 접속 정보를 yaml에 하드코딩하지 않는다.
- **API Docs**: springdoc-openapi 3.3.1 (`framey-common/framey-web`, Swagger UI)
- **Validation**: spring-boot-starter-validation
- **Code Quality**: Checkstyle 10.26.1, Naver checkstyle 규칙 (`framey-common/checkstyle/naver-checkstyle-rules.xml`, `framey-common`은 Gradle 모듈이 아닌 상위 폴더), `maxWarnings=0`, `maxErrors=0` — 위반 시 빌드 실패
- **Test**: JUnit 5 (`useJUnitPlatform`), spring-boot-starter-test, `spring-boot-starter-webmvc-test` (MockMvc용)
- **Monitoring**: `framey-monitoring` 모듈 + Actuator (`/actuator/health`로 health check)

## Architecture

### Module Structure
- `docs/guide-docs` — 공통 개발·인프라 가이드.
- `docs/claude-review-docs` — Compound Engineering의 Plan·Solution 기록. `.claude`, `.github`, `.githooks`는 루트에 유지한다.
- `framey-common` — Gradle 모듈이 아닌 상위 폴더(자체 `build.gradle`/소스 없음). Checkstyle 규칙(`framey-common/checkstyle`)과 하위 모듈 `framey-exception`, `framey-web`, `framey-jpa`, `framey-messaging`, `framey-redis`, `framey-security`를 담는다.
- `framey-common/framey-exception` (`:framey-common:framey-exception`) — 웹 기술에 의존하지 않는 예외 계약. `ErrorCode`·`ErrorType`(`framey.web.response`), `BusinessException`·`TooManyRequestsException`(`framey.web.exception`)만 둔다. 패키지는 `framey-web`과 같은 `framey.web.*`를 유지하며, 도메인은 이 모듈의 타입만 예외로 쓴다.
- `framey-common/framey-web` (`:framey-common:framey-web`) — `framey-exception`을 `api`로 의존한다. 공통 응답(`SuccessResponse`, `ErrorResponse`), 공통 오류 코드(`CommonErrorCode`), `ErrorType`→HTTP 상태 변환(`ErrorHttpStatus`), Web/Validation/Swagger/`CommonExceptionHandler`. 패키지 `framey.web.*`.
- `framey-common/framey-jpa` (`:framey-common:framey-jpa`) — JPA 공통. 기반 엔티티 `BaseEntity`(`createdAt`) ← `BaseAuditEntity`(+`updatedAt`) ← `DeletableBaseAuditEntity`(+`deletedAt`, `markDeleted(now)`/`clearDeletedAt()`)와 `JpaAuditingAutoConfiguration`(JPA Auditing 활성화, `Clock` 기반 `DateTimeProvider`, `AutoConfiguration.imports`로 등록). 패키지 `framey.jpa`.
- `framey-common/framey-messaging` (`:framey-common:framey-messaging`) — RabbitMQ 공통(Transactional Outbox). `framey-jpa`만 `api`로 의존하고 `framey-web`(웹 계층)에는 의존하지 않는다. 패키지 `framey.messaging.*`, 계층 구조는 `inter-service-communication` skill의 "Messaging Module Layout" 참조. 빈은 컴포넌트 스캔이 아니라 `MessagingAutoConfiguration`의 `@Import`/`@Bean`으로 등록한다. 엔티티·Repository 스캔은 `@AutoConfigurationPackage(basePackages = "framey.messaging")`로 등록하며 `@EnableJpaRepositories`를 쓰지 않는다 — 쓰면 `DataJpaRepositoriesAutoConfiguration`이 물러나 서비스 자체 Repository가 스캔되지 않는다(`ServiceRepositoryScanIntegrationTest`가 검증). (adapter/serializer/publisher는 `@ConditionalOnMissingBean`). outbox 테이블(`outbox_event`)은 이를 사용하는 서비스가 자체 Flyway 마이그레이션으로 생성한다 (member: `V2__create_outbox_event.sql`).
- `framey-common/framey-redis` (`:framey-common:framey-redis`) — Redis 재시도 자동 구성(`redisRetryTemplate`). 현재 member-service가 비회원 세션과 발급 횟수 제한에 사용한다. 패키지 `framey.redis`.
- `framey-common/framey-security` (`:framey-common:framey-security`) — 인증 검증·인가·요청 제한. JWT·비회원 토큰 인증 필터(`BearerAuthenticationFilter`)·`@AuthUser`, 세션 확인 Port(`MemberSessionValidator`, `VisitorSessionValidator`), 비회원 허용 경로(`VisitorAccessProperties`), `RateLimiter`를 담는다. `framey-web`만 `api`로 의존한다. 토큰 발급·재발급·폐기와 인증 API는 member-service에 있고, 비회원 세션의 저장(Redis)·발급·수명 정책도 member-service가 소유한다. 다른 서비스는 `framey.auth.session-check.base-url`로 member의 내부 API를 호출해 확인한다 — 회원 `GET /api/v1/member/internal/{sessionId}?memberId=`, 비회원 `GET /api/v1/visitor/internal/session/status`(활성 여부)·`POST /api/v1/visitor/internal/verify`(식별자 반환·TTL 연장). 이 호출은 HTTPS가 기본이다 — `base-url`이 HTTP면 `framey.auth.session-check.allow-insecure-http: true`(기본 `false`)와 `allowed-insecure-hosts`의 해당 호스트를 함께 설정해야 하고, 없으면 기동이 실패한다(`prod` 프로필은 허용 설정 자체를 거부한다). 현재 local·test는 `localhost`, DEV는 `member-dev`를 허용하며 DEV의 평문 HTTP는 정책 예외다(`docs/guide-docs/infrastructure-docs/DEV인프라구성.md`). 패키지 `framey.security.*`. 비회원 세션은 `POST /api/v1/visitor/auth`가 토큰을 발급하고(IP당 10분에 20회), Redis `auth:visitor:{토큰 해시}`에 마지막 이용 시점부터 30분 보관한다(`framey.auth.visitor.*`). 회원 세션은 `member_sessions`에 저장하고 `POST /api/v1/members/auth/reissue`(공개 경로)·`/logout`과 세션 확인 API를 제공한다(시간 정책은 `framey.auth.member.*`의 `MemberTokenProperties`, JWT 서명 개인키는 `framey.auth.signing.private-key`의 `JwtSigningProperties`가 맡는다). **소셜 로그인이 아직 없어 회원 토큰을 처음 발급하는 API는 없다** — `MemberSessionService.issueMemberToken(memberId)`를 로그인 Service에서 호출한다.
- `framey-monitoring` — 모니터링·Actuator 공통 설정과 로깅/traceId(`TraceIdFilter`, `@LogActivity`, `logback-spring.xml`). 패키지 `framey.monitoring.*`, 상세는 아래 "Logging & Tracing" 참조.
- `framey-application/{member,collage,archive}-service` — 각각 독립 실행 가능한 Spring Boot 앱. `framey-common:framey-web`, `framey-common:framey-jpa`, `framey-monitoring`을 `implementation`으로 의존. 이벤트를 발행하는 서비스(현재 member)는 `framey-common:framey-messaging`을, 인증 요청을 검증하는 서비스(현재 member·collage·archive)는 `framey-common:framey-security`를, Redis를 쓰는 서비스(현재 member)는 `framey-common:framey-redis`를 `implementation`으로 추가 의존.
- `framey-infrastructure` — Docker Compose(`docker/{dev,local,test}/docker-compose-*.yml`), nginx, swagger-dev 등 배포 인프라. Gradle 모듈 아님.
- **자동화 스크립트 구조**: 용도별 폴더로 나눈다. `.github/scripts/{ci,cd,repository}`(CI 빌드 재시도 / 배포 결과 알림 / Ruleset 점검)와 `.github/scripts/ai/{review,compound}`(Claude 사후 리뷰 / Compound 검증), `framey-infrastructure/scripts/{deployment,rollback,maintenance,verification,lib}`(배포 진입·실행 / 스냅샷·롤백 / 로그·이미지·스냅샷 정리 / 런타임 검증 / 공용 Lock·인증). 워크플로우 파일명은 `{책임}-{세부기능}.yml`이다 — `ci.yml`(PR CI)·`cd-dev.yml`(dev 배포)·`ai-architecture-review.yml`·`ai-compound.yml`·`ai-compound-badge.yml`(AI 도구 이름이 아닌 책임 기준). Compose 파일명은 `docker-compose-{환경}.yml`이다(`docker/dev/docker-compose-dev.yml`·`docker-compose-rabbitmq.yml`, `docker/local/docker-compose-local.yml`, `docker/test/docker-compose-test.yml`) — 프로젝트 이름은 파일 안의 `name:`이 정하므로 파일명·폴더를 바꿔도 볼륨·컨테이너 이름은 그대로다. **파일명 컨벤션**: 디렉터리·셸 스크립트·실행 Python 스크립트는 kebab-case, import되는 Python 모듈(`scripts/lib`, `tests`)은 snake_case, `.github`·`framey-infrastructure` 안의 YAML은 `.yml`로 통일한다(도구가 이름을 고정한 `.coderabbit.yaml`, Spring `application*.yaml`은 예외). 스크립트·워크플로우를 옮기거나 이름을 바꾸면 문서·`.dockerignore`·테스트의 참조도 함께 고친다 — `test_repository_layout.py`가 폴더 구성, 파일명 컨벤션, 이전 경로 잔존, 문서·워크플로우가 참조하는 경로의 실존을 검증한다.
- **소스 루트**: 모든 Java 소스는 `{모듈}/src/main/java` 하위에 있다. 서비스 모듈의 패키지 루트는 `framey.{domain}` (member → `framey.member`, collage → `framey.collage`, archive → `framey.archive`), 공유 모듈은 `framey.web`/`framey.jpa`/`framey.messaging`/`framey.redis`/`framey.security`/`framey.monitoring`. 파일 탐색 전 `find {모듈}/src/main/java -type d`로 실제 패키지 구조를 확인한다.

### Dependency Rules
- 서비스 간 직접 의존 금지 — 서비스는 공유 모듈(`framey-common/*`, `framey-monitoring`)만 의존.
- `framey-common/**`/`framey-monitoring` 변경은 3개 앱 서비스(member/collage/archive) 재배포 트리거 (`deploy-dev.sh`의 파일 규칙, swagger/nginx/RabbitMQ는 제외).
- 새 코드는 해당 서비스 모듈 내부에 작성한다.
- 2개 이상 서비스에서 사용하는 기술적 공통 기능만 공유 모듈 승격을 검토한다.
- 도메인별 Entity, DTO, Event는 공유 모듈로 이동하지 않는다. 토큰 발급·세션 생명주기는 member-service에 두고, 2개 이상 서비스가 쓰는 인증 검증만 `framey-security`에 둔다.
- 공유 모듈 변경은 사용자 승인 후 진행한다.

### Architecture Rules(ArchUnit)

- ArchUnit 의존성은 루트 `build.gradle`의 `subprojects`에서 공통 제공된다 (`com.tngtech.archunit:archunit-junit5`).
- **역할 분담**: ArchUnit은 패키지 의존·어노테이션·계층 접근처럼 정적으로 검증 가능한 규칙을 담당한다. 트랜잭션 경계의 의미, 이벤트 계약 호환성, 설계 의도 판단처럼 기계 검증이 어려운 규칙은 Claude 검증과 리뷰에 남긴다.
- **테스트 작성 책임**: 아키텍처 테스트는 각 서비스(`framey.{domain}` 패키지)의 담당자가 해당 도메인 설계에 맞게 작성한다. 팀 공통 규칙은 모든 서비스에 적용하고, 서비스 고유 규칙은 담당자가 추가한다.
- **팀 공통 검증 대상** (아래 규칙 위반은 PR CI에서 자동 실패해야 한다):
  - 서비스 간 직접 의존 금지 — `framey.{domain}`는 다른 서비스의 `framey.{domain}` 패키지를 의존하지 않는다.
  - `@RestController`는 `..infrastructure..` 패키지에 의존하지 않는다.
  - `@RestController`는 `@Entity` 클래스에 의존하지 않는다 (Entity 응답 노출 금지).
  - `..infrastructure.event.handler..`의 Handler는 `..infrastructure.persistence..`에 직접 의존하지 않는다.
  - `framey.jpa`는 서비스 패키지와 `framey.web`/`framey.monitoring`에 의존하지 않는다.
  - `@Scheduled` 및 반복 선언 컨테이너 `@Schedules` 메서드는 `..infrastructure.scheduler..`에만 둔다.
  - `..application..`은 JPA(`jakarta.persistence`, `javax.persistence`), Hibernate, Spring ORM JPA, Spring Data, Spring AMQP 및 RabbitMQ Client에 직접 의존하지 않는다. Spring 트랜잭션 추상화는 허용한다.
- **구현 위치**: 서비스별 `src/test/java/framey/{domain}/architecture/TeamArchitectureRulesTest.java`(서비스 공통 의존 규칙 및 스케줄러 위치·application 기술 의존 금지), `framey-common/framey-jpa`의 `JpaArchitectureTest`(JPA 공통 모듈 독립성). member는 추가로 `MemberLayerArchitectureTest`로 Port/Adapter 구조(application→infrastructure 비의존, domain→바깥 계층 비의존, 출력 포트는 인터페이스이고 구현체는 infrastructure, `infrastructure.event.publisher`는 출력 포트 구현, domain→HTTP 상태·웹 기술 비의존, application→presentation 비의존, `presentation.internal`의 Controller는 `@Hidden`)를 검증한다 — 서비스 고유 규칙이라 팀 공통이 아니다. `framey-messaging`은 `MessagingArchitectureTest`로 서비스·`framey.web`·`framey.monitoring` 비의존, application/domain→바깥 계층 비의존, 브로커 기술 격리 및 위 두 규칙을 검증한다. collage·archive는 `{Domain}LayerArchitectureTest`로 domain의 바깥 계층·HTTP 상태·웹 기술 비의존을, `framey-exception`은 `ExceptionArchitectureTest`로 Spring·Jakarta 비의존을, `framey-security`는 `SecurityArchitectureTest`로 서비스 비의존을 검증한다. 새 서비스를 추가하면 `TeamArchitectureRulesTest`를 함께 만든다.
- **`@AnalyzeClasses` 범위**는 `framey.{domain}`으로 한정하고 `ImportOption.DoNotIncludeTests`를 사용한다.
- 아직 클래스가 없는 모듈/패키지에 적용하는 규칙에는 `.allowEmptyShould(true)`를 사용한다.
- 공통 규칙의 추가·수정은 팀 합의 후 진행하고, 해당 테스트와 이 문서를 함께 갱신한다.

### Domain
- MVP1 엔티티·필드 설명: `docs/guide-docs/common-docs/엔티티관련문서.md` (작성 규칙은 아래 항목)
- JPA Entity는 프로젝트 기반 엔티티를 상속한다 — 생성 시각만 필요하면 `BaseEntity`, 수정 시각도 필요하면 `BaseAuditEntity`, 삭제(탈퇴) 시각까지 필요하면 `DeletableBaseAuditEntity`. 생성·수정 시각은 JPA Auditing(`@CreatedDate`/`@LastModifiedDate`)이 채우므로 Entity에서 `@PrePersist`/`@PreUpdate`로 직접 넣지 않는다. 삭제 시각은 Auditing 대상이 아니므로 도메인 메서드에서 `markDeleted(now)`로 명시적으로 기록하고 복구는 `clearDeletedAt()`으로 한다(`now`는 Service에서 만들어 인자로 받는다). 삭제 컬럼명이 다르면 `@AttributeOverride`로 맞춘다(예: `Member`의 `deletedAt` → `withdrawn_at`).
- Entity 간 불필요한 양방향 연관관계를 생성하지 않는다.
- 다른 서비스의 Entity/Repository를 직접 참조하지 않는다.
- 다른 서비스의 Entity와 JPA 연관관계를 생성하지 않는다.
- 다른 서비스의 식별자는 ID 값으로 참조한다.
- 동일 서비스 내부의 도메인 간 의존성은 해당 서비스의 도메인 경계에 따른다.
- 시각 필드는 `Instant`(DB `TIMESTAMPTZ`)를 사용한다 (기반 엔티티의 `createdAt`/`updatedAt`/`deletedAt` 포함). `LocalDateTime`을 쓰지 않는다. 도메인 메서드는 현재 시각을 인자로 받는다(`withdraw(now)`, `updateLastLoginAt(now)`, `OutboxEvent.create(..., now)`) — `Instant.now()`는 Service/Adapter에서 만든다.
- Entity는 필드와 생성 팩터리만 간단하게 둔다. 클래스에 `@NoArgsConstructor(access = PROTECTED)`와 `@AllArgsConstructor(access = PRIVATE)`를 붙이고, 정적 팩터리 `of(...)`(`Member`는 `create(...)`)는 ID와 상태 값까지 선언한 필드를 모두 인자로 받아 전체 인자 생성자를 호출한다. 팩터리 안에서 `null`이나 기본값을 채우지 않는다. 새로 저장할 객체는 호출하는 쪽에서 ID에 `null`을 넘긴다(값을 넣으면 저장이 실패한다). 예외로 인자가 많은 `PhotoSlot`·`CollageArchive`의 `of`는 ID(와 `@Version`)를 받지 않고 새 객체를 만들며, 저장된 값을 전부 지정해 만들 때는 `restore`를 쓴다. 생성·수정·삭제 시각은 인자로 받지 않는다. 상태를 바꾸는 메서드(`withdraw` 등)는 필드 대입만 한다. 단 회원 세션(`MemberSession`·`UsedRefreshToken`·`RefreshToken`)은 예외로 도메인이 스스로 규칙을 지킨다 — 아래 "회원 토큰 정책" 항목 참조.
- 여러 컬럼을 record(`@Embeddable`)로 묶지 않고 Entity 필드로 둔다. `@Column`은 컬럼명이 필드명의 snake_case와 다르거나 `updatable = false`처럼 동작이 달라질 때만 붙이고 `nullable`·`length`·`columnDefinition`은 적지 않는다(스키마는 Flyway가 정한다).
- 도메인 값 객체가 필요하면 record로 `vo`, 업무 enum은 `constant`에 두고 생성 입력용 `spec`은 만들지 않는다. 길이·개수 제한은 상수 클래스로 빼지 않고 숫자로 적는다. 서비스별 오류 코드는 `domain.exception`에 둔다.
- 필수값, 길이, 업무 규칙은 Entity가 아니라 Service에서 검증한다. 위반 시 `BusinessException`과 도메인 오류 코드를 사용한다. DB 제약 조건이 최종 방어선이다.

### Database Migration (Flyway)
- 스키마의 기준은 Flyway 마이그레이션이다. `ddl-auto`는 모든 프로필(local/dev/test)에서 `validate`이며 Hibernate가 스키마를 생성·수정하지 않는다.
- 마이그레이션 위치: `framey-application/{service}/src/main/resources/db/migration/{service}/V{n}__{설명}.sql`. history 테이블은 서비스별로 `flyway_schema_history_{service}`를 쓴다 (dev/test는 서비스들이 같은 DB·스키마를 공유한다).
- 스키마를 공유하므로 다른 서비스가 먼저 마이그레이션한 테이블이 이미 있을 수 있다 — 모든 서비스는 `baseline-on-migrate: true` + `baseline-version: 0`으로 통일해, "비어 있지 않은 스키마인데 자기 history 테이블이 없는" 상태에서도 기동이 거부되지 않게 한다. 서비스별로 이 값을 다르게 두지 않는다.
- Entity를 추가·변경하면 같은 PR에서 새 `V{n}` 파일을 추가한다 — 누락하면 `validate` 때문에 기동이 실패한다.
- 마이그레이션 DDL에 `IF NOT EXISTS`/`IF EXISTS`를 쓰지 않는다 — 수동 생성된 잔여 테이블이 있으면 조용히 건너뛰고 스키마 차이가 `validate` 단계에서야 드러난다. 충돌은 migrate 시점에 실패시켜 바로 발견한다.
- 이미 적용된(병합된) 마이그레이션 파일은 수정하지 않는다 (checksum 불일치). 변경은 새 버전으로 추가한다.
- `framey-messaging`의 `outbox_event` 테이블은 해당 모듈을 사용하는 서비스(현재 member-service)의 마이그레이션에서 만든다. `OutboxEvent` 컬럼·인덱스를 바꾸면 사용하는 모든 서비스에 마이그레이션을 추가한다.
- 구독 서비스의 멱등 처리 테이블(`processed_event`)은 구독 서비스의 마이그레이션에서 만든다.

### Application
- Controller에 비즈니스 로직을 작성하지 않는다.
- Service 입력의 필수값·형식은 입력 record 어노테이션으로 선언하고, 업무 규칙(약관 기간, 프레임 슬롯 구성 등)은 Service에서 검증한다.
- Service는 `@Service` + `@RequiredArgsConstructor` 생성자 주입을 사용한다.
- 조회 전용 작업에는 `@Transactional(readOnly = true)`, 변경 작업에는 쓰기 트랜잭션을 사용한다.
- Controller용 DTO와 Service용 DTO를 분리한다. Entity를 응답으로 반환하지 않는다.

### Inter-service Communication

- **통신 수단**: 같은 서비스 내부 도메인 간 → Spring `ApplicationEvent`. 서비스 간 비동기 → RabbitMQ(`framey-messaging` Outbox). 외부 시스템·동기 호출 → HTTP.
- 내부 Spring Event는 서비스 내부 계약이다 — 다른 서비스가 알아야 하는 사실은 별도 RabbitMQ 이벤트로 발행하고, 내부 이벤트 클래스를 Payload로 재사용하지 않는다.
- 다른 서비스의 Entity, Repository, Service를 직접 참조하지 않는다 — 통신은 정의된 계약(Port/Adapter)을 통해 수행한다.
- 상세 규칙(구현 구조, 트랜잭션 경계, 재시도)은 `inter-service-communication` skill을 따른다.

### Infrastructure Structure

각 서비스는 자신의 Infrastructure 구현을 독립적으로 관리한다.

- `infrastructure/persistence`: Repository Adapter 및 JPA 구현
- `infrastructure/client`: HTTP Client 구현
- `infrastructure/client/dto`: HTTP 통신 전용 DTO
- `infrastructure/event/dto`: RabbitMQ 이벤트 Payload DTO
- `infrastructure/event/publisher`: 이벤트 발행 Adapter
- `infrastructure/event/handler`: 이벤트 수신 Handler

### Event Rules

- 이벤트 DTO는 각 서비스 내부에서 관리한다.
- 도메인별 이벤트 DTO를 framey-common 하위 모듈에 추가하지 않는다.
- 이벤트 Payload에 Entity를 직접 포함하지 않는다.
- 이벤트 계약은 발행자와 구독자가 동일하게 해석할 수 있어야 한다.
- 이벤트 스키마 변경 시 기존 구독자와의 호환성을 검토한다.
- 이벤트 Handler에서는 비즈니스 로직을 작성하지 않는다.
- Handler는 이벤트 DTO를 Application DTO로 변환하여 Service에 위임한다.
- 이벤트 발행은 Application Port를 통해 수행한다.
- RabbitMQ 관련 구현은 Infrastructure 계층에 둔다.
- 메시지 중복 전달을 가정하고 멱등성을 고려한다. 실패 시 재시도/DLQ 정책을 정의한다.
- **메시지 계약**: exchange `framey.events`(topic), routing key `{도메인}.{과거형}`(예: `member.created`). 헤더 `messageId`=eventId(UUID, 멱등 키), `eventType`=routing key. 본문은 이벤트 DTO JSON이며 `schemaVersion`을 포함한다 (envelope 없음). 상세는 `inter-service-communication` skill.
- **구독 설정**: 큐 `{구독서비스}.{이벤트}`(예: `archive.member-created`), DLX `framey.events.dlx`, DLQ `{큐}.dlq`. `spring.rabbitmq.listener.simple.default-requeue-rejected: false` + `retry.max-retries`(Spring Boot 4는 `max-attempts`가 아니라 `max-retries` — 최초 1회는 제외한 재시도 횟수. 잘못 쓰면 조용히 무시된다). 재시도해도 결과가 같은 실패(필수 헤더 누락 → `AmqpRejectAndDontRequeueException`, 본문 변환 실패)는 `RabbitListenerRetrySettingsCustomizer`로 재시도에서 제외해 바로 DLQ로 보낸다.
- **구독 컨버터**: `JacksonJsonMessageConverter`는 Spring Boot `JsonMapper`를 주입받아 만들고 `FAIL_ON_UNKNOWN_PROPERTIES`를 끈다 — 발행 측이 필드를 추가해도 구독이 깨지지 않게 한다.
- 이벤트 발행은 트랜잭션 커밋 후에 수행한다 — 상세는 `inter-service-communication` skill 참조.

### 현재 상태
- `member-service`는 `domain.model.account`의 `Member`·`SocialAccount`, `domain.model.session`의 `MemberSession`, `domain.model.terms`의 `TermsVersion`·`MemberAgreement`를 둔다. `Member`는 `DeletableBaseAuditEntity`를 상속하고 `nickname`(선택·유니크, 가입 때는 `null`)·`profileImageUrl`(MVP1은 `null`로 기본 이미지 표시)·`onboardingCompleted`(기본 `false`, 필수 약관 동의와 확인 완료 시 `true`)·`lastLoginAt`만 가지며, 탈퇴는 `withdrawn_at`(=`deletedAt`) 유무로 표현한다(별도 `deleted` 플래그·status enum 없음). 소셜 계정 정보(`provider`, `provider_id`, `name`, `email`)는 `SocialAccount`(`social_members`, `BaseEntity` 상속)가 `memberId` 값으로 회원을 참조한다.
- `member-service`의 회원·비회원 세션은 업무별 하위 패키지 `session`에 둔다.
  - `application`: `dto.session`, `port.out.session`, `port.out.token`(Access Token 발급·재발급 응답 암호화), `service.session`.
  - `config`: `@ConfigurationProperties`는 `config.properties`에 둔다. 빈은 `@Service`·`@Component`·`@Repository`로 등록하고 JWT 서명용 `JwtEncoder`만 `JwtSigningConfiguration`에서 만든다. 공유 모듈의 `RedisRateLimiter`만 `MemberServiceApplication`에서 `@Import`한다. `MemberSchedulingConfiguration`은 Outbox 스케줄링 설정과 관계없이 `@Scheduled`를 켠다.
  - `infrastructure`: 비회원 세션 저장소는 `persistence.redis.session`, 회원 세션 저장소는 `persistence.jpa.session`, 사용한 Refresh Token 이력은 `persistence.jdbc.session`, 세션 확인 Port 구현과 토큰 발급·암호화는 `security`(암호화는 `AesReissueResponseCipher`, 저장 형식 변환은 `ReissueResponseSerializer`), 재발급 응답 정리는 `scheduler`.
  - `presentation`: 앱이 호출하는 API는 `external`, 다른 서비스가 호출하는 `/internal/**`·`/api/v1/{도메인}/internal/**` API는 `internal`로 나누고 각각 `controller`와 `dto.response`를 둔다. 문서화 인터페이스는 `external.docs`에만 두며 `internal`의 Controller에는 `@Hidden`을 붙인다.
- 회원 토큰 정책: Access Token은 RS256 JWT 30분, Refresh Token은 `{sessionId}.{난수}`이며 난수의 SHA-256 해시만 저장한다. 로그인은 마지막 재발급부터 30일 유지한다(일반 API 요청은 만료를 연장하지 않는다). 재발급마다 두 토큰을 바꾸고 세션을 30일로 연장하며, 만료·폐기된 세션은 재발급하지 않는다. 재발급 요청은 `Idempotency-Key`(앱이 만든 UUID)가 필수다. 이미 사용한 토큰은 같은 요청 ID로 10초 안에 재시도하고 그 결과로 받은 토큰이 아직 현재 토큰일 때만 최초 응답을 다시 주고, 아니면 세션을 폐기한다. 발급한 적 없는 토큰은 401로 거부하되 세션은 유지한다. 폐기 후 401을 던지므로 `reissueMemberToken`의 `noRollbackFor = RefreshTokenReusedException.class`를 빼지 않는다. 최초 응답은 이전 Refresh Token으로 만든 키로 암호화해 두고 스케줄러가 1분마다 만료된 응답만 비우며, 재사용 감지에 쓰는 이력 행은 지우지 않는다. 세션 규칙은 도메인이 결정하고 Service는 조회·토큰 생성·암호화·저장 순서만 맡는다 — `MemberSession`은 `create`로만 만들고, `canRetry`가 재시도 허용 여부를 판단하며, `rotate`는 비활성 세션을 `IllegalStateException`으로 거부하고 이전 토큰의 `UsedRefreshToken`을 반환한다(저장은 Service). 폐기는 `logout`·`revokeForTokenReuse`로 하고 이미 비활성인 세션은 바꾸지 않는다. 도메인은 `framey.security`에 의존할 수 없으므로 `AUTH-005` 401 응답은 Service가 만든다.
- 회원 가입·로그인·탈퇴와 보관함·프레임의 Service는 아직 없다. 만들 때 적용할 규칙: 탈퇴한 지 30일이 되는 순간부터 복구를 막는다. 탈퇴했거나 온보딩 전인 회원은 로그인시키지 않는다. 필수 약관 미동의와 종류에 맞지 않는 응답은 거부한다. 탈퇴하면 `MemberSessionService.revokeAll(memberId)`로 모든 기기의 세션을 폐기한다. 보관함은 회원당 100개이며 비어 있는 가장 작은 칸을 쓰고, 이전 시각의 저장 결과로 덮어쓰지 않는다. 프레임은 사진 1~6장이고 슬롯 번호는 1부터 사진 수까지 중복 없이 채우며, `MASK` 슬롯에만 마스크 키를 필수로 둔다.
- `member.created` 구독(archive의 Handler·`processed_event` 멱등 처리·재시도/DLQ)은 별도 브랜치에서 구현한다 — 구독 큐가 없는 동안 `member.created`를 발행하면 `NO_ROUTE`로 반송되어 재시도 끝에 FAILED가 된다. `member-service`는 `application/port/out/event/MemberEventPublisher` Port → `infrastructure/event/publisher/OutboxMemberEventPublisher`(→ `OutboxRecorder`)로 발행한다 — 발행 쪽 기준 패턴. Port는 회원 저장 후(식별자 부여 뒤) 같은 쓰기 트랜잭션에서 호출해야 하고(`MANDATORY`, 없으면 `IllegalTransactionStateException`), 저장되지 않은 회원은 `IllegalStateException`(메시지는 `MemberErrorCode.UNSAVED_MEMBER_EVENT_NOT_ALLOWED`)이다. 라우팅 키는 `infrastructure/event/constant/MemberRoutingKeys`, Payload `MemberCreatedPayload`(record, `schemaVersion` 1)는 생성자에서 불변식을 검증한다. 회원가입 Service에서의 호출 연결은 아직 없다.
- `collage-service`는 `domain.model`에 `Theme`·`FrameTemplate`·`PhotoSlot`(enum은 `domain.model.constant`), `archive-service`는 `domain.model`에 `CollageArchive`를 둔다.
- 회원은 소셜 플랫폼 하나로만 가입한다 — `SocialAccount`의 `member_id`·`provider`·`provider_id`는 `updatable = false`이고(`name`·`email`은 매핑상 막지 않으며 변경 메서드도 없다) `(provider, provider_id)`·`member_id`·`email`은 각각 유니크다(`uk_social_member_provider`/`_member`/`_email`). Entity는 이메일을 정규화하지 않는다 — 공백 제거·소문자 정규화와 미제공·미인증의 `null` 저장(`null`은 유니크 대상이 아니다)은 가입 Service에서 적용할 규칙이며, `V3`는 기존 행만 정규화해 옮겼다. 같은 검증된 이메일로 다른 플랫폼에 가입하는 것을 DB 제약으로도 막는다(MVP1 정책 — 가입 Service는 앞서 조회해 기존 가입 플랫폼을 안내하고, 동시 가입은 이 제약이 최종으로 막는다). 이후 한 회원에 소셜 계정을 여러 개 연결하게 되면 `member_id` 유니크와 함께 이 이메일 유니크도 "다른 회원과의 중복만 막는" 규칙으로 다시 설계한다. "최근 로그인한 플랫폼"은 별도 필드 없이 `SocialAccount.provider`로 응답한다 (플랫폼 전환 없음). 스키마는 `V3__split_social_member.sql` 하나가 `members`에서 소셜 컬럼을 `social_members`로 옮기고(이메일은 소문자로 이전), 닉네임을 필수·유니크로, 프로필 URL을 `TEXT`로 바꾼다. 이후 `V5`가 닉네임을 nullable로 되돌리고 `V6`이 `V3`에서 채운 `member_{id}` 닉네임을 비운다 — 가입 때 닉네임을 만들지 않는다.
- 비로그인 사용자는 DB에 저장하지 않는다. `members` 레코드는 소셜 로그인으로 인증된 회원만 가진다.
- 마케팅 수신 동의 같은 알림 관련 필드는 요구사항이 정해지지 않아 아직 없다 — 추가 전에 동의 의미와 기본값을 먼저 정한다.

### Messaging Module Layout (`framey-common/framey-messaging`)
- `domain`/`application`/`infrastructure`/`config` 계층으로 나뉘며 빈은 `MessagingAutoConfiguration`의 `@Import`/`@Bean`으로 등록한다. 계층별 상세 구성, 발행 3단계(선점→발행→결과 반영), 설정 키·스레드풀·예외 정책은 `inter-service-communication` skill의 "Messaging Module Layout"을 따른다.

### Error Handling
- 예외 처리 요약: `docs/guide-docs/common-docs/예외처리관련문서.md`
- 도메인별 예외 클래스를 만들지 않는다 — 업무 규칙 위반은 모든 계층에서 `BusinessException` + 도메인 `ErrorCode`로 던진다. 전용 예외는 그 타입을 따로 구분해 처리하는 곳이 있을 때만 `BusinessException`을 상속해 둔다. 현재는 `TooManyRequestsException`(`Retry-After` 헤더)과 member의 `RefreshTokenReusedException`(재발급 트랜잭션을 롤백하지 않고 세션 폐기를 남긴다) 둘이다.
- `ErrorCode`는 코드·메시지와 오류의 종류(`ErrorType`)를 가진다 (`("MEMBER-001", "메시지", ErrorType.CONFLICT)` 형태). `HttpStatus`는 두지 않는다. 종류는 `BAD_REQUEST`·`UNAUTHORIZED`·`FORBIDDEN`·`NOT_FOUND`·`METHOD_NOT_ALLOWED`·`CONFLICT`·`TOO_MANY_REQUESTS`·`INTERNAL_SERVER_ERROR`·`SERVICE_UNAVAILABLE`이고, HTTP 상태 변환은 `framey-web`의 `ErrorHttpStatus` 한 곳이 맡는다(`CommonExceptionHandler`, Swagger, 인증 필터가 함께 쓴다).
- 종류 선택: 입력·규칙 위반 `BAD_REQUEST`, 인증 실패 `UNAUTHORIZED`, 권한 없음 `FORBIDDEN`, 현재 상태와 충돌(이미 탈퇴한 회원, 이미 완료된 온보딩, 중복 가입) `CONFLICT`, 협력 대상(Redis·DB·다른 서비스) 장애 `SERVICE_UNAVAILABLE`.
- 계층별 책임: Application(Service)은 업무 규칙과 존재·중복·소유자 확인, Infrastructure는 DB·외부 기술 예외 중 의미를 아는 것만 `BusinessException`으로 변환하고 모르는 예외는 그대로 던진다(예: 소셜 계정 유니크 제약 → 409 도메인 코드).
- 서버가 발견한 결함(불변식 위반, 설정 누락 등)은 `IllegalStateException`으로 던진다 (메시지는 `ErrorCode`의 메시지를 쓰고 원본 예외가 있으면 cause로 보존). `CommonExceptionHandler`가 ERROR 로그를 남기고 `CM-003` 500으로 응답한다. `@Repository` 안에서는 Spring이 `IllegalStateException`을 `InvalidDataAccessApiUsageException`으로 바꾸므로 업무 오류를 이 타입으로 표현하지 않는다.
- `CommonExceptionHandler`는 5xx를 ERROR, 그 외를 WARN으로 기록한다. `INTERNAL_SERVER_ERROR` 종류의 코드를 `BusinessException`으로 던져도 도메인 코드를 숨기고 `CM-003`으로 응답한다. 응답 메시지는 항상 `errorCode.getMessage()`이므로 `(errorCode, message)` 생성자의 메시지는 로그용이다. `ConstraintViolationException`(Service 입력 검증 실패)은 `400 / CM-005`다.
- 도메인 `ErrorCode`는 각 서비스 모듈에 생성한다 (`{서비스 Prefix}-###` 형식 — member `MEMBER-###`, collage `COLLAGE-###`, archive `ARCHIVE-###`, `framey.web.response.ErrorCode` 인터페이스 구현). `framey-common/framey-web`에는 공통 코드(`CommonErrorCode`, `CM-xxx`)만 둔다.
- Swagger의 `@ApiErrorCodeExample`은 `value`(enum)와 `include`(enum 이름)만 받고 상태는 `ErrorType`에서 읽는다. 종류가 다른 코드도 한 어노테이션에 함께 적을 수 있다. `include`에 없는 이름을 적으면 문서 생성이 실패한다. 내부 오류는 도메인 코드를 노출하지 않고 `500 / CM-003` 예제 하나로 합치며 기존 동명 예제는 덮어쓰지 않는다.
- `HttpRequestMethodNotSupportedException`은 `405 / CM-002`와 `Allow` 헤더, 인증 정보 누락은 `BusinessException(CommonErrorCode.AUTHENTICATION_REQUIRED)`로 `401 / CM-006`으로 처리한다. `HttpMediaTypeNotSupportedException`·`HttpMediaTypeNotAcceptableException`은 각각 `415`·`406`과 `CM-001` JSON으로 응답하고 프레임워크의 지원 타입 헤더를 유지한다. 406도 공통 오류 본문을 전달하기 위해 JSON Content-Type을 명시한다.
- 잘못된·누락된 JSON, 필수 파라미터·헤더 누락, 타입 변환·입력 검증 실패는 `400 / CM-005`다. 단 `HandlerMethodValidationException.isForReturnValue()`가 true이면 서버 반환값 결함이므로 `500 / CM-003`이다.
- 컨트롤러에서 `try-catch`로 예외 응답을 만들지 않는다 — `CommonExceptionHandler`(`@RestControllerAdvice`)가 처리한다.
- 오류 응답은 `ErrorResponse`(`status`, `code`, `message`, `errors`), 성공 응답은 `SuccessResponse`(`data`, `message`)로 통일한다. 성공 응답: `SuccessResponse.of(data)`, `of(data, message)`, 데이터 없으면 `of(message)`. 값이 없는 `data`·`message`·`errors`는 응답에서 생략하고 성공 여부는 HTTP 상태로 구분한다. `errors`는 입력 검증 실패의 필드별 사유(`field`, `reason`)이며 제약 어노테이션의 `message`가 그대로 노출된다.

### Logging & Tracing (`framey-monitoring`)
- **자동 적용**: `MonitoringAutoConfiguration`이 `TraceIdFilter`와 `LogActivityAspect`를 등록한다. 서비스는 `framey-monitoring` 의존만 있으면 되고 별도 설정이 필요 없다.
- **traceId 흐름**: `TraceIdFilter`(`@Order(HIGHEST_PRECEDENCE)`)가 요청마다 MDC `traceId`를 넣고 응답 헤더 `X-Trace-Id`로 돌려준다. 유효한 요청 헤더(`[A-Za-z0-9_-]{1,64}`)는 이어받고, 없거나 형식이 틀리면(로그 인젝션 방지) 16자리 hex를 새로 만든다. 필터가 최우선이라 `CommonExceptionHandler` 로그에도 traceId가 찍힌다. 요청이 끝나면(예외 포함) MDC에서 제거한다 (`TraceIdFilterTest`).
- **로그 포맷**: `logback-spring.xml`이 CONSOLE(색상)·FILE(`logs/{spring.application.name}.log`, 10MB·14일 롤링)을 모두 쓴다. 패턴에 `[앱이름] [traceId]`가 들어가며 MDC가 없는 부팅·미계측 작업은 `none`이며, Outbox와 재발급 응답 정리 스케줄러는 백그라운드 traceId를 사용한다. `logs/`는 gitignore 대상이다. 로거 `framey`는 `local,test` 프로필에서만 DEBUG, 그 외는 root INFO — 패키지 루트가 `framey.*`이므로 `com.framey`로 쓰지 않는다.
- **요청 밖 작업의 traceId**: 스케줄러 등 백그라운드 작업은 `framey-messaging`의 `BackgroundTraceId.open("접두어")`로 `접두어-8자리` traceId를 열고(`try-with-resources`), `open`의 반환 타입은 `MDC.MDCCloseable`이 아니라 `AutoCloseable`을 구현한 `BackgroundTraceId`다. `close()`는 이전 traceId가 있으면 복원하고 없으면 제거하며 다른 MDC 키는 건드리지 않는다(중첩·예외 시에도 복원). 다른 스레드풀로 넘기는 작업은 `MdcTaskDecorator`로 장식 시점의 호출자 MDC 전체를 전파하고, 성공·예외에 관계없이 작업 스레드의 이전 MDC를 복원한다(이전 값이 없으면 clear). 새 `@Scheduled`·비동기 작업을 추가하면 둘 중 하나를 적용한다.
- **알려진 한계**: RabbitMQ 메시지 헤더에는 `traceId`가 없다(계약은 `messageId`, `eventType`뿐). 구독 서비스의 Handler 로그는 발행 요청과 이어지지 않으므로, 구독 Handler는 `messageId`를 로그에 남기고 traceId가 필요하면 `BackgroundTraceId`로 새로 연다. 헤더에 traceId를 싣는 것은 메시지 계약 변경이므로 팀 합의 후 진행한다.
- **`@LogActivity("작업명")`**: 메서드 단위 `[START]/[SUCCESS]/[FAIL] elapsed=ms` 로그(AOP, 스프링 빈 메서드에만 동작). 현재 사용처는 없다. 예외는 `[FAIL]`에서 ERROR로 한 번 남기고 다시 던지므로, 같은 예외를 호출부에서 중복 로깅하지 않는다.
- **민감 정보 마스킹**: 콘솔·파일 출력은 모두 `MaskingPatternLayout`을 거치며 `SensitiveDataMasker`가 메시지와 예외 스택까지 `***`로 가린다. 대상은 이름이 `token`·`secret`·`password`·`privateKey`·`apiKey`·`credential`·`authorization`·`cookie`·`jwt`·`encryptedResponse`로 끝나는 필드, `...Token[value=...]`, 이름이 없어도 형식으로 알 수 있는 JWT·Bearer·개인키·43자 난수 토큰·쿠키 헤더·URL 속 비밀번호·이메일이다. 그래서 record에 마스킹용 `toString()`을 따로 만들지 않는다. 민감한 값을 담는 필드는 위 이름으로 끝나게 짓고, 그럴 수 없으면 `SensitiveDataMasker`에 규칙과 테스트를 추가한다. 마스킹은 실수를 막는 안전장치이므로 민감한 값을 일부러 기록하지 않는다.
- **로깅 우회 차단**: 로그는 `@Slf4j`의 `log`로만 남긴다. `System.out`/`System.err`, `printStackTrace()`, 다른 로깅 라이브러리, `LoggerFactory` 직접 사용(테스트 코드는 허용)은 Checkstyle `[framey-logging]` 규칙이 `pre-commit`·`pre-push`·PR CI에서 막는다. 서비스별 `logback*.xml`·`logging.config`로 공통 설정을 바꾸거나 서비스가 `framey-monitoring`에 의존하지 않으면 `test_repository_layout.py`가 PR CI에서 막는다.
- 로그에 비밀번호·토큰·개인정보를 남기지 않는다. 예외 응답에는 내부 메시지·원인을 싣지 않는다(`IllegalStateException` 등 예상하지 못한 `Exception` → `CM-003`).

## Testing

- **단위 테스트**: Spring 컨텍스트·외부 인프라 없이 도메인 규칙, 서비스 분기, 직렬화 및 로깅 동작을 검증한다. `MemberTest`, `SocialAccountTest`, `OutboxEventTest` 같은 도메인 테스트는 JPA 어노테이션이 있어도 DB·RabbitMQ 없이 실행된다. MockMvc standalone 예외 처리 테스트도 외부 인프라를 사용하지 않는다.
- **통합 테스트**: `@SpringBootTest`로 실제 자동 구성·Repository 등록·트랜잭션·PostgreSQL 잠금 등을 검증한다. `OutboxTransactionIntegrationTest`는 실제 PostgreSQL을 사용하되 브로커 confirm은 mock으로 제어한다. 전체 서비스 컨텍스트 테스트를 실행할 때는 테스트 PostgreSQL `localhost:5434`, RabbitMQ `localhost:5673`, Redis `localhost:6380`을 미리 기동한다. 접속 env와 IDE 직접 실행 주의사항은 Essential Commands의 Test 항목을 따른다.
- **아키텍처 테스트**: ArchUnit으로 운영 클래스만 정적 분석한다(`ImportOption.DoNotIncludeTests`). 서비스 공통 규칙은 `TeamArchitectureRulesTest`, 모듈 고유 규칙은 해당 architecture 테스트에서 관리한다. DB·RabbitMQ 없이 동작하며 런타임 트랜잭션 의미를 대신 검증하지 않는다.
- **표시 이름**: 모든 JUnit 테스트 메서드(`@Test`, `@ParameterizedTest` 등)에 검증 조건과 기대 결과를 설명하는 한국어 `@DisplayName`을 작성한다. ArchUnit의 필드형 `@ArchTest`는 `@DisplayName` 적용 대상이 아니므로 의미 있는 규칙명·`because`/`as`로 설명한다.
- 변경한 영역의 테스트를 먼저 실행한 뒤 필요하면 `./gradlew test`로 전체 회귀를 확인한다. 테스트 실행 여부와 인프라 제약은 결과에 명시한다.

## CI/CD (dev 브랜치 기준)

로컬 Git Hooks(`.githooks/`, 위 Essential Commands 참조)가 1차 검증 계층이며, 이후 PR CI → 병합 → Deploy + Claude 사후검증 순으로 이어진다.

### PR CI (`.github/workflows/ci.yml`)
- **트리거**: `dev`/`main` 대상 PR (`opened`, `synchronize`, `reopened`)과 `workflow_call`(dev 배포 workflow가 `compile` 그룹으로 재사용)
- **구성**: `build`(애플리케이션 검증) · `docker-build` · `infrastructure`(인프라 회귀 테스트 + 셸 문법 검사) job을 `CI Required`(Ruleset 필수 체크)가 집계한다.
- **실행**: `.github/scripts/ci/gradle-with-retry.sh build testCodeCoverageReport` (Checkstyle + 테스트 + ArchUnit 통과 필수). Gradle 실패 출력에서 Maven/Gradle 저장소의 HTTP 429가 확인될 때만 최대 3회까지 재시도하고 컴파일·테스트 실패는 재시도하지 않는다.
- **Docker 이미지 빌드 검증**: `docker-build` job이 member/collage/archive를 matrix로 dev 배포와 같은 Dockerfile·`.dockerignore` 컨텍스트로 `docker build`한다. Gradle 빌드는 `.dockerignore`를 거치지 않아 `**/out/` 같은 제외 규칙으로 소스(`application/port/out` 등)가 빠지는 문제를 잡지 못하기 때문이다(`.dockerignore`는 `!**/src/**/out/` 예외로 `.gitignore`와 맞춘다). `.dockerignore`·Dockerfile·소스 패키지명(`out` 등)을 바꾸면 이 job이 통과해야 한다.
- **SonarCloud**: `gradle-with-retry.sh sonar -Dsonar.qualitygate.wait=true` — Quality Gate 실패 시 PR CI 실패. `SONAR_TOKEN`이 없는 PR(fork 등)에서는 Sonar 단계만 건너뛰고 빌드·테스트는 유지. 커버리지는 `sonar.coverage.jacoco.xmlReportPaths`(`build.gradle`)로 멀티모듈 JaCoCo XML 수집.
- **설정 값**: `SONAR_TOKEN`(secret), `SONAR_PROJECT_KEY`(repo variable), organization `team-framey`, host `https://sonarcloud.io`
- **인프라**: postgres:16-alpine 서비스 컨테이너(5432), `TEST_DB_URL`/`TEST_DB_USER`/`TEST_DB_PASSWORD` env로 테스트 DB 주입. rabbitmq:3-management-alpine 서비스 컨테이너(host 5673→5672, `application-test.yaml`의 포트와 일치해야 함), `TEST_RABBITMQ_USER`/`TEST_RABBITMQ_PASSWORD` env 주입. redis:7-alpine 서비스 컨테이너(host 6380→6379), `TEST_REDIS_HOST`/`PORT`/`PASSWORD` env 주입 — RabbitMQ 서비스 컨테이너의 `RABBITMQ_DEFAULT_USER/PASS`와 job env 값이 같아야 한다.
- **검증 도구 역할**: CodeRabbit은 PR 단계에서 변경분의 구현 정확성·보안·주석 위생과 Actions·스크립트·Compose 설정 오류만 점검(스타일·미사용 선언·설계 판단은 하지 않음), SonarCloud는 버그·취약점·커버리지 게이트, ArchUnit·Checkstyle은 기계적 구조 규칙을 PR 단계에서 차단한다. Claude는 병합 후 설계 의도·아키텍처(도메인 경계, 트랜잭션 의미, 이벤트·API 계약 호환성)만 판단하며 위 도구가 이미 잡았거나 CI가 통과시킨 항목은 중복 지적하지 않는다. CodeRabbit은 아키텍처 규칙 위반을 판단하지 않는다(`.coderabbit.yaml`의 `path_instructions`로 명시).

### Claude Architecture Review (`.github/workflows/ai-architecture-review.yml`)
- **트리거**: `dev` 대상 PR `closed` + `merged == true` — 병합 후 사후 검증 (배포 차단 아님). Dependabot이 연 PR(`pull_request.user.login == 'dependabot[bot]'`)은 Secrets(`ANTHROPIC_API_KEY`)를 받지 못해 Claude 호출이 실패하므로 `gate`에서 건너뛴다. 의존성 업데이트 정책은 `.github/dependabot.yml`(월간·minor/patch 그룹)
- **분석 기준**: 최신 dev가 아닌 해당 PR의 `merge_commit_sha` 체크아웃. diff(`git diff {merge_sha}^1 {merge_sha}`)와 변경 파일 목록(`compare/{merge_sha^1의 SHA}...{merge_sha}` API)도 같은 SHA로 고정하고, 체크아웃 SHA가 `merge_commit_sha`와 다르면 실패시킨다. `gh pr diff`·`pulls/{N}/files`는 호출 시점의 PR head를 읽어 체크아웃과 어긋날 수 있어 쓰지 않는다 (기록: `docs/claude-review-docs/solutions/infrastructure/pin-architecture-review-diff-to-merge-sha.md`)
- **구조**: 4개 job — `gate`(문서 전용 PR 판정) → `analyze`(read 권한, Claude 분석 + 출력 스키마 검증 + artifact 저장) → `publish-report`(GitHub App 토큰으로 dev에 보고서 커밋·push, 최대 5회 재시도) / `publish-issues`(`GITHUB_TOKEN`으로 중복 제거 후 Issue 게시)
- **보고서 push**: `actions/create-github-app-token`으로 Framey Report Bot 토큰 발급 → ruleset bypass 등록으로 dev 직접 push 허용. checkout에 App 토큰 사용, 커밋 author는 `{app-slug}[bot]`
- **출력 검증**: `issues.json` 스키마 검증 + 추적 파일 변경 검사. `.claude/*`·`CLAUDE.md`는 `base.sha`/`merge_commit_sha` 중 하나와 일치할 때만 허용(액션의 설정 복원 대응), `.analysis/` 외 새 파일은 실패
- **분석 프롬프트**: `.claude/commands/pr-verify.md` — 입력은 `.analysis/`(PR diff, CodeRabbit 리뷰, SonarCloud 이슈, CI 결과 `ci-status.json`, 기존 Issue), 출력은 보고서 + `issues.json` 두 파일로 제한
- **지침은 base 기준**: 분석 지침(`pr-verify.md`, `CLAUDE.md`, `SKILL.md`)과 준비 스크립트(`.github/scripts/ai/review/prepare-analysis.py`)는 PR이 바꿀 수 있는 병합 커밋이 아니라 병합 직전 base 커밋(`merge^1`)에서 가져온다. Claude는 `.analysis/guidelines/`만 규칙으로 따르고 체크아웃의 `CLAUDE.md`·`.claude/`는 분석 대상 코드로만 읽는다. base에 스크립트가 아직 없는 도입 PR만 병합 커밋의 것을 쓴다(경고 출력).
- **토큰 절감**: `.analysis/guidelines/`는 변경 파일에 관련된 지침만 담는다 — `CLAUDE.md`는 `Project Summary`/`Architecture`/`Testing`/`Language Conventions` 섹션을 기본으로, `CI/CD` 섹션은 `.github`·`framey-infrastructure` 등 인프라 변경이 있을 때만 포함하고, 스킬은 관련 경로가 바뀐 것(경로 힌트가 없는 스킬은 항상)만 포함한다. 새 `CLAUDE.md` 섹션이나 스킬을 추가하면 `prepare-analysis.py`의 `ALWAYS_SECTIONS`/`SKILL_PATH_HINTS`에 반영 여부를 정한다.
- **diff 제외·크기 제한**: 잠금 파일, 이미지·바이너리, 빌드 산출물, `.claude/reports/**`는 diff에서 제외하고, 크기 상한(전체 200KB·파일당 40KB·150파일, `CLAUDE_REVIEW_DIFF_*` Variable로 조정) 안에서 운영 코드 → 설정 → 테스트 순으로 채운다. 잘리거나 빠진 파일은 `diff-meta.json`에 기록되고 Claude는 체크아웃된 코드를 직접 읽는다.
- **문서 전용 PR 생략**: `gate` job이 변경 파일이 모두 `docs/**`·`*.md`·`.claude/reports/**`·이미지이면 분석을 건너뛴다(`CLAUDE_REVIEW_SKIP_DOCS_ONLY=false`로 끈다). 판정 패턴은 `prepare-analysis.py`의 `DOC_ONLY_PATTERNS`와 같게 유지한다(테스트가 일치를 검증).
- **Issue 근거 검증**: `validate-issues.py`가 `files`의 파일 존재와 `evidence`(`path`/`line`/`snippet`)의 라인 일치(±2줄)를 병합 SHA 기준으로 검사하고, 맞지 않는 Issue는 게시하지 않고 `issues-rejected.json`에 사유를 남긴다. `category`는 `architecture|domain|api|persistence|event|test|security|infrastructure`이며 `infra`는 `infrastructure`로 통일한다(Compound 문서 폴더명과 같다).
- **모델·시간 설정**: 모델은 Repository Variable `CLAUDE_REVIEW_MODEL`/`CLAUDE_COMPOUND_MODEL`(미설정이면 `claude-haiku-4-5`), 최대 턴은 `CLAUDE_REVIEW_MAX_TURNS`(40)/`CLAUDE_COMPOUND_MAX_TURNS`(25)로 바꾼다. 모든 AI job에 `timeout-minutes`가 있다(gate 5, analyze 25, 게시 10, compound generate 20·publish 15).
- **코드 오너**: 현재 단계에서는 `.github/CODEOWNERS`를 두지 않는다. 팀원 리뷰를 도입하는 엔티티 작업 시점에 도메인별 오너를 정해 다시 추가하고, 그때 Ruleset의 "Require review from Code Owners"도 함께 켠다. 오너를 둘 때는 규칙마다 2명 이상 지정해야 작성자 본인 PR의 승인 교착을 피한다.
- **보고서**: `.claude/reports/pr-{N}-review.md` — 동일 경로 덮어쓰기로 재실행 시 갱신
- **Issue 중복 제거**: `.github/scripts/ai/review/publish-issues.sh` — 본문 `<!-- claude-dedup: KEY -->` 마커로 동일 문제 식별. open이면 재발견 댓글, closed면 critical/major만 재오픈, `claude-occurrence` 마커로 동일 PR 댓글 중복 방지
- **동시성**: `concurrency: claude-analysis-pr-{N}`로 동일 PR 직렬화
- **필요 시크릿**: `ANTHROPIC_API_KEY`, `REPORT_APP_ID`, `REPORT_APP_PRIVATE_KEY` (외에 `GITHUB_TOKEN`, `SONAR_TOKEN` 사용). `@claude compound`는 추가로 `COMPOUND_PUSH_TOKEN`(저장소 contents 쓰기 권한)이 필수다.

### Compound Engineering (`.github/workflows/ai-compound-badge.yml`)
Claude가 만든 `claude-review` Issue를 해결하면서 해결 지식을 저장소에 축적하는 흐름. 배지는 결과 표시일 뿐, 핵심은 기록의 재사용이다.
- **흐름**: Claude Issue 자동 생성(`publish-issues.sh`, 변경 없음) → 개발자가 Issue를 `Closes #N`으로 연결한 PR 작성 → Compound Engineering 플러그인으로 Plan → Work → Review → Compound 수행 → PR 시 기록 검증 → 성공 시 배지 자동 표시
- **대상 판별**: PR에 연결된(`closingIssuesReferences`) Issue 중 `claude-review` 라벨이 있는 PR만 검증. 그 외 PR은 배지 없음, 병합 차단 없음. fork PR은 토큰 권한상 제외.
- **검증 기준** (`.github/scripts/ai/compound/verify-compound.sh`): `docs/claude-review-docs/plans/*.md`(Plan 기록) + `docs/claude-review-docs/solutions/**/*.md`(Compound 기록, frontmatter `title/category/tags/issue/pr/applied_to` 필수, `pr`은 현재 PR 번호와 일치해야 함) + `applied_to`로 지정한 `CLAUDE.md`/`.claude/skills/**/SKILL.md`가 **같은 PR에서 갱신**되어야 함. Work/Review 단계 자체는 산출물로 증명할 수 없어 검증하지 않는다. **검증 스크립트는 PR이 아니라 base 브랜치 체크아웃(`base/`)에서 실행**하고 PR 체크아웃(`pr/`)은 데이터로만 읽는다 — PR이 검증 스크립트를 바꿔 스스로를 통과시킬 수 없다(검증 로직 변경 PR에는 경고가 표시되며 변경분은 병합 후부터 적용된다). base에 스크립트가 아직 없는 최초 도입 PR만 PR의 스크립트로 부트스트랩한다. 단 `pull_request` 이벤트는 PR의 workflow 파일을 쓰므로 workflow 파일 변경은 사람 리뷰(필수 승인)로 막는다.
- **지식 축적**: 기록 형식은 루트 `COMPOUND_ENGINEERING.md`, 작업 시작 시 기존 기록 조회·승격 규칙은 `.claude/skills/compound-knowledge/SKILL.md`. 재사용 가능한 규칙은 `CLAUDE.md`(프로젝트 전반) 또는 해당 `SKILL.md`(계층별)로 승격해 기존 AI 개발 환경과 통합한다.
- **`@claude compound` 권한 분리**: `ai-compound.yml`은 `generate`(contents 읽기 전용, Claude 실행, 변경분을 아티팩트로 전달)와 `publish`(아티팩트 경로를 다시 검증해 반영·커밋·push)로 나뉜다. push는 `COMPOUND_PUSH_TOKEN`만 사용한다 — 기본 토큰(`GITHUB_TOKEN`)으로 push한 커밋은 PR CI를 다시 실행하지 않아 필수 체크가 멈추므로 폴백하지 않고, 시크릿 미등록은 Claude 호출 전에 PR 댓글로 안내하며 실패한다. push 직전에 토큰의 저장소 쓰기 권한도 확인한다.
- **rename 처리**: `compound-changes.py`는 내용이 같은 이동(R100)을 문서 영역(`docs/`, 이전 `claude-review-docs/`·`guide-docs/`, `.claude/`) 안의 위치 이동일 때만 증빙에서 제외하고, 문서 영역 밖에서 plans/solutions로 옮겨 온 같은 내용의 파일은 새 문서로 센다.
- **배지**: 성공 시 PR 본문에 `<!-- compound-engineering-badge:start/end -->` 블록으로 삽입, 재검증에서 실패하면 제거(재실행해도 본문이 늘어나지 않는다). 필요 권한 `pull-requests: write`. 검증 결과가 `fail`이면 배지 갱신 후 `Enforce Result` 단계가 workflow를 실패시켜 PR에 실패 체크가 표시된다 — 병합 차단은 Ruleset에서 `Compound Badge` 체크를 필수로 지정해야 적용된다(대상이 아닌 PR은 `not-applicable`이라 통과).
- **플러그인**: 설치/명령 이름은 버전에 따라 다르다(`/workflows:*` 또는 `/ce-*`) — 플러그인 문서 기준으로 사용. 산출물 경로는 프로젝트 지정 경로(`docs/claude-review-docs/plans`, `docs/claude-review-docs/solutions`)을 유지한다.

### Dev Deploy (`.github/workflows/cd-dev.yml`)
- **Actions 구성**: 실행 화면에는 `compile`(`ci.yml` 재사용 — 애플리케이션·Docker·인프라 검증)과 `deploy`(SSH 배포 + 결과 알림) 두 그룹만 보인다. CI가 실패하면 `deploy`는 배포 step을 건너뛰고 알림 후 실패로 끝난다.
- **트리거**: `dev` 브랜치 push → SSH로 dev EC2 접속 후 `/opt/framey/bin/deploy-dispatch.sh "${DEPLOY_SHA}"` 실행 (`DEPLOY_SHA`는 `github.sha`를 `env`/`envs`로 전달해 스크립트에 expression을 직접 보간하지 않는다, `command_timeout: 60m`, job `timeout-minutes: 60`). dispatcher는 repo 밖 고정 경로에 설치 — 서버 최초 설정: `sudo mkdir -p /opt/framey/bin && sudo cp framey-infrastructure/scripts/deployment/deploy-dispatch.sh /opt/framey/bin/ && sudo chmod +x /opt/framey/bin/deploy-dispatch.sh`
- **실행 구조**: `deploy-dispatch.sh`(EC2 고정 진입점) — `flock` 획득 → `git fetch` → TARGET이 `origin/dev`의 ancestor인지 검증 → **checkout 전에** 구형 배포 skip(TARGET이 마지막 성공 SHA의 ancestor면 조기 종료) → 서버 tracked 변경 감지 시 거부 → **checkout 전에 이전 상태 확보**(마지막 성공 SHA가 현재 HEAD일 때만 — 현재 HEAD의 Compose를 `docker/dev/.docker-compose-previous.yml`로, 실행 중인 nginx 컨테이너의 `default.conf`를 `.git/framey-dev-previous/`로 복사해 `PREVIOUS_COMPOSE`/`PREVIOUS_NGINX_CONF`로 전달 — 롤백 스냅샷이 "배포 대상"이 아닌 "이전" 설정을 쓰게 하고 bind mount 시점 문제를 피한다) → detached HEAD로 TARGET checkout → **해당 커밋의** `deploy-dev.sh` 실행. checkout과 배포 실행이 모두 같은 잠금 범위 안에 있어 동시 배포 충돌 방지. `deploy-dev.sh` 직접 실행 시 HEAD!=TARGET 가드로 차단됨. `FORCE_FULL=true` 환경변수로 수동 full deploy 가능.
- **변경 감지**: `deploy-dev.sh`가 `.git/framey-dev-success`(마지막 성공 SHA)와 대상 SHA의 `git diff`로 누적 변경분 판단. 워크플로우에는 paths-filter가 없고 파일 규칙은 전부 이 스크립트에 있다:
  - **`framey-common/checkstyle/*`** → 배포 없음(빌드 검증 전용 설정, 런타임 영향 없음). case 순서상 아래 공유 모듈 규칙(`framey-common/**`)보다 **먼저** 매칭되어야 하므로 순서를 바꾸지 않는다.
  - **공유 모듈**(`framey-common/**`, `framey-monitoring`, 루트 `build.gradle`/`settings.gradle`/`gradle.properties`, `gradle/*`, `gradlew`, `gradlew.bat`, `.dockerignore`, `.github/scripts/ci/gradle-with-retry.sh`) → 앱 3개(member/collage/archive)만 선택. `gradle-with-retry.sh`는 `.github/*` 제외 규칙보다 **먼저** 매칭되어야 한다.
  - **개별 서비스**(`framey-application/{서비스}/*`) → 해당 앱만
  - **`framey-infrastructure/swagger-dev/*`** → swagger만, **`framey-infrastructure/nginx/*`** → nginx만
  - **`framey-infrastructure/docker/dev/docker-compose-rabbitmq.yml`** → RabbitMQ만(`RABBITMQ=true`, 앱 재빌드 없음). case 순서상 아래 공통 인프라 규칙(`docker/dev/*`)보다 **먼저** 매칭되어야 하므로 순서를 바꾸지 않는다.
  - **`framey-infrastructure/docker/dev/docker-compose-redis.yml`** → Redis만(`REDIS=true`, 앱 재빌드 없음). RabbitMQ 규칙과 마찬가지로 `docker/dev/*`보다 먼저 매칭되어야 한다.
  - **배포 인프라**(`framey-infrastructure/docker/dev/*`(rabbitmq·redis compose 제외), `.github/workflows/cd-dev.yml`) → 앱 3개 + swagger + nginx 전체 (RabbitMQ·Redis는 제외). 호스트에서 실행되는 `framey-infrastructure/scripts/*`·`systemd/*`·`tests/*`는 컨테이너 이미지에 영향이 없어 **재빌드하지 않는다**(EC2 비용 절감, 필요하면 `FORCE_FULL=true`)
  - **무시 대상**(`.github/*`(`gradle-with-retry.sh` 제외), `.claude/*`, `docs/*`·`guide-docs/*`·`claude-review-docs/*`(이전 루트 문서 경로는 이동 커밋의 삭제 감지용으로도 제외), `CLAUDE.md`, `COMPOUND_ENGINEERING.md`, `README.md`, `.coderabbit.yaml`, `.editorconfig`, `.gitattributes`, `.gitignore`, `.githooks/*`, `framey-infrastructure/docker/local/*`, `framey-infrastructure/docker/test/*`) → 배포 없음
  - **full deploy**(앱 3개 + swagger + nginx + RabbitMQ + Redis): `FORCE_FULL=true`, 마지막 성공 SHA 유실, 비선형 이력(브랜치 갈라짐), dirty 표식이나 롤백 pending이 남아 있을 때
  - 어떤 규칙에도 매칭되지 않는 변경 파일은 WARNING으로 출력한 뒤 **전체 배포**를 선택한다 (변경 누락 방지 — 새 디렉터리 추가 시 위 case 규칙에 매핑을 추가해 불필요한 전체 배포를 피한다).
- **동시 배포 제어**: `concurrency: dev-deploy`(workflow 직렬화) + `deploy-dispatch.sh`의 `flock`(`.git/framey-dev.lock`, 최대 20분 대기). 이미 배포된 SHA로의 구형 배포 요청은 자동 skip. **Lock은 dispatcher가 실제로 획득**하고 fd 9로 `deploy-dev.sh` → `rollback-dev.sh`/`prune-*.py`에 상속된다. 하위 스크립트는 환경변수 선언이 아니라 "fd 9가 Lock 파일이고 실제로 점유 중"인지(`scripts/lib/deployment_lock.py`)를 확인해 재사용하고, 상속된 Lock이 없으면(수동 실행) 직접 획득한다. `FRAMEY_DEPLOY_LOCK_HELD` 같은 선언 변수는 쓰지 않는다.
- **RabbitMQ 독립 배포**: RabbitMQ는 `docker-compose-rabbitmq.yml`(project `framey-dev-rabbitmq`)로 앱 compose와 분리되어 있고, 둘은 **external 네트워크 `framey-dev`** 를 공유한다. `deploy-dev.sh`는 배포 대상이 있으면(앱 또는 RabbitMQ) ① `framey-dev` 네트워크 존재 확인(없으면 `docker network create`) → ② `DEV_RABBITMQ_*` 4개 env(앱 배포 시 `DEV_DB_*` 3개도)가 비어 있으면 즉시 실패 → ③ RabbitMQ 컨테이너가 꺼져 있거나 RabbitMQ compose가 변경됐으면 `up -d` → ④ 컨테이너 healthcheck `healthy` 폴링(최대 200s) → ④-1 `rabbitmqctl authenticate_user`로 `DEV_RABBITMQ_USER/PASSWORD`가 브로커에 실제 존재하는지 검증(볼륨의 기존 계정과 다르면 실패) → ⑤ 그 후에야 앱 빌드·배포를 진행한다. 앱이 RabbitMQ보다 먼저 뜨지 않도록 순서를 유지한다.
- **RabbitMQ 변경 시 연동 검증**: RabbitMQ만 변경/재기동된 배포에서는 이번에 배포하지 않은 앱(member/collage/archive)의 `/actuator/health`를 추가로 확인한다(브로커 재기동 후 재연결 검증).
- **RabbitMQ dev 운영 주의**: 관리 UI(15672)는 `127.0.0.1`에만 바인딩된다(SSH 터널로 접근). AMQP 5672는 호스트에 노출하지 않고 `framey-dev` 네트워크 내부에서 `DEV_RABBITMQ_HOST=rabbitmq`(compose `hostname`/서비스명), `DEV_RABBITMQ_PORT=5672`로 접속한다. 계정은 볼륨 첫 기동 시에만 생성되므로 `DEV_RABBITMQ_USER/PASSWORD` 변경 시 기존 볼륨 계정은 자동 갱신되지 않아 배포의 계정 검증 단계에서 실패한다. 데이터를 지우는 볼륨 재생성 대신 `docker exec framey-dev-rabbitmq rabbitmqctl change_password <user> <password>`(또는 `add_user` + `set_permissions`)로 계정을 맞춘다. 앱 컨테이너는 기동 시점의 `DEV_RABBITMQ_*` 값을 그대로 유지하고 배포는 변경된 앱만 재생성하므로, 계정을 바꾼 뒤에는 `FORCE_FULL=true`로 full deploy해 member/collage/archive 모두 새 자격증명으로 재생성한다 — 일부 앱만 배포하면 나머지 앱은 이전 계정으로 연결해 실패한다(계정 검증은 브로커 기준이라 이 불일치를 잡지 못한다). 서버에서 수동으로 실행할 때는 CI가 SSH 세션으로 넘기는 값을 `deploy-dev.sh`가 셸 환경변수로만 읽으므로(서버 env 파일은 읽지 않는다), 실행 전에 같은 셸에서 `DEV_RABBITMQ_HOST`/`PORT`/`USER`/`PASSWORD`와 `DEV_DB_URL`/`USER`/`PASSWORD`를 새 값으로 `export`한다 — 빠뜨리면 env 검증 단계에서 앱 재생성 전에 배포가 중단된다.
- **Dev 배포 필요 설정(Redis·인증)**: GitHub secrets `DEV_REDIS_PASSWORD`, `DEV_INTERNAL_API_SECRET`, `DEV_JWT_PUBLIC_KEY`, `DEV_JWT_PRIVATE_KEY`와 서버의 `/etc/framey/dev.htpasswd`가 필요하다. 없으면 앱 배포가 env 검증 단계에서 중단된다. Redis는 `docker-compose-redis.yml`(project `framey-dev-redis`)로 앱과 분리해 띄운다.
- **Dev 배포 필요 설정**: GitHub secrets `DEV_RABBITMQ_USER`/`DEV_RABBITMQ_PASSWORD`, repository variables `DEV_RABBITMQ_HOST`/`DEV_RABBITMQ_PORT`를 등록하고 workflow `envs`에 전달한다(DB와 동일 방식). 누락 시 배포가 env 검증 단계에서 중단된다. `deploy-dispatch.sh`를 수정했다면 `/opt/framey/bin/`의 사본도 다시 복사해야 반영된다. 서버 사본이 저장소 버전과 다른지는 배포 때 자동 감지한다 — dispatcher가 자신의 SHA-256을 `FRAMEY_DISPATCHER_SHA256`으로 넘기고 `deploy-dev.sh`가 저장소 버전과 비교해 불일치·정보 없음(구버전 사본)이면 재설치 명령과 함께 WARNING을 출력한다(`DISPATCHER_VERSION_STRICT=true`면 배포를 중단).
- **배포**: checkout된 커밋의 `deploy-dev.sh`가 변경 서비스만 `docker compose build` → NGINX 변경 시 새 conf를 임시 컨테이너(`framey-dev` 네트워크, letsencrypt ro 마운트)에서 `nginx -t` 사전 검증 — 실패 시 컨테이너 재생성 전에 배포 중단 → `up -d --no-build --no-deps` → 검증 전부 통과 시에만 성공 SHA 기록 (실패 시 state 미갱신 → 다음 배포가 누적 diff 재계산)
- **NGINX conf 주의**: `default.conf`는 단일 파일 bind mount라 checkout으로 inode가 바뀌면 기존 컨테이너가 이전 설정을 참조할 수 있다 → NGINX 변경 시 `compose up --force-recreate`로 컨테이너를 재생성해 새 파일을 다시 마운트한다.
- **검증**: RabbitMQ healthcheck `healthy` 확인 → 앱 `/actuator/health` `"UP"` 폴링(최대 200s) → nginx·swagger 컨테이너 미실행 시 ERROR로 즉시 실패(DEV는 상시 실행 환경 전제) → `nginx -t` + reload는 항상 실행 → `/health` + swagger 응답 → `https://dev-swagger.framey.kr/` 외부 검증 → OpenAPI 검증(nginx/swagger 변경 시 3개 앱 전부, 앱만 변경 시 해당 앱만) → `X-Trace-Id` 전달 검증(요청 헤더 값이 응답 헤더에 **한 번만** 돌아오고, `docker logs`의 nginx access log에 같은 `traceId=`가 실제로 출력되는지까지 확인). Nginx는 `TraceIdFilter`와 같은 형식(`^[A-Za-z0-9_-]{1,64}$`)만 이어받고 아니면 `$request_id`를 쓰며, 앱 응답 헤더는 `proxy_hide_header` 후 Nginx가 `add_header ... always`로 한 번만 내려준다(502/504 포함). 변경 파일이 있으나 배포 대상이 없으면 NOTICE로 파일 목록 출력.
- **부분 배포 실패·롤백**: 성공 SHA 미기록은 "다음 배포가 누적 diff를 재시도"하게 만들 뿐 컨테이너를 되돌리지는 않는다. 앱 배포 전에 `snapshot-dev.py`가 실행 중 컨테이너의 image ID를 `framey-rollback/{service}:{snapshot-id}`로 태깅하고 환경변수·Nginx 설정·이전 Compose를 `.git/framey-dev-rollbacks/{id}/`(0700/0600, 시크릿 포함이라 게시 금지)에 보관한다. 복구는 `rollback-dev.sh <snapshot>`(`ROLLBACK_SCHEMA_COMPATIBLE=true` 필수, 기본 수동; 배포 중 자동 복구는 `AUTO_ROLLBACK=true` opt-in)이며 이미지 존재·ID를 먼저 검증한 뒤 `--no-build --pull never`로 복원하고 `.git/framey-dev-rollback-pending`으로 다음 배포를 전체 배포로 만든다. **RabbitMQ(이미지·계정·볼륨·메시지)와 DB 스키마는 복원하지 않는다** — 롤백은 RabbitMQ가 healthy일 때만 진행한다. 마지막 성공 SHA가 현재 HEAD와 같아 이전 Compose·Nginx 설정을 확보한 경우(`PREVIOUS_DEPLOYMENT_SHA`가 BASE와 일치)에만 스냅샷을 만들고, 아니면 경고 후 생략한다. 5개 서비스가 모두 담긴 완전한(`complete: true`) 스냅샷만 롤백에 쓴다.
- **스냅샷·로그·리소스 보존**: 스냅샷은 최근 3개(`ROLLBACK_KEEP`, 최소 2)와 롤백 pending·현재 스냅샷을 보존한다. 정리는 이미지와 파일 삭제가 원자적이지 않으므로 2단계다 — 디렉터리를 `.pruning-{id}`로 rename(즉시 롤백 대상에서 제외) → 이미지 태그 제거 → 디렉터리 삭제, 중단되면 다음 배포가 이어서 마무리하고 디렉터리 없는 `framey-rollback/*` 고아 태그도 제거한다. 배포 로그는 `.git/framey-dev-logs/{UTC시각}-{sha12}-{pid}/`에 남고 성공 7일·최대 20개, 실패 30일·최대 50개(미종료 로그는 24시간 보호 후 실패 취급, `LOG_*` 환경변수로 조정), 구버전 `/tmp/framey-deploy.*`는 7일 후 삭제한다. 배포 성공 후 dangling 이미지와 72시간 지난 BuildKit 캐시를 정리한다(`docker image prune`/`builder prune`, 롤백 태그 이미지는 영향 없음).
- **EC2 비용 관련 설정**: 서비스 빌드는 기본 1개씩 순차(`COMPOSE_PARALLEL_LIMIT`, `DEV_BUILD_PARALLELISM`)라 Gradle 메모리 피크가 낮고, JVM은 `-XX:MaxRAMPercentage=65 -XX:+UseSerialGC -XX:TieredStopAtLevel=1`(`DEV_JAVA_TOOL_OPTIONS`로 조정), 컨테이너 한도는 `DEV_APP_MEMORY_LIMIT`(기본 768m)·`DEV_APP_CPUS`다. `.dockerignore`는 인프라·CI 파일을 컨텍스트에서 제외해 무관한 변경이 Gradle 레이어 캐시를 깨지 않게 한다. 인스턴스를 줄이기 전에 `docker stats`·`OOMKilled`로 실제 사용량을 확인한다.
- **DB 스키마**: 앱 기동 시 Flyway가 서비스별 마이그레이션을 적용하고 `ddl-auto: validate`로 검증한다 (위 "Database Migration (Flyway)" 참조). dev DB에 수동으로 DDL을 적용하지 않는다 — Entity 변경 PR에 `V{n}` 파일이 없으면 기동 후 healthcheck 실패로 배포가 중단된다. dev에 손으로 만든 동명 테이블이 남아 있으면 해당 `V{n}`이 실패하므로 먼저 정리한다.
- **포트**: member 8081 / collage 8082 / archive 8083
- **SSL**: 호스트 certbot + systemd timer로 갱신 (`framey-infrastructure/systemd/framey-certbot-renew.{service,timer}` — 하루 2회, deploy-hook으로 nginx reload). 서버 최초 설정:
  - `sudo cp framey-infrastructure/systemd/framey-certbot-renew.{service,timer} /etc/systemd/system/`
  - `sudo systemctl daemon-reload && sudo systemctl enable --now framey-certbot-renew.timer`
  - 검증: `systemctl list-timers framey-certbot-renew` (활성 확인), `sudo certbot renew --dry-run` (갱신 dry-run)
- **Container Health**: 7개 컨테이너 모두 compose `healthcheck` 보유 — 앱 3개는 actuator, swagger는 `GET :8080/`, nginx는 `GET /health`(`default.conf` 정의), RabbitMQ는 `rabbitmq-diagnostics check_running && check_port_connectivity`, Redis는 `redis-cli ping`

### Branch Flow
- feature/* → dev (PR: CodeRabbit 리뷰 + CI + SonarCloud Quality Gate) → 병합 시 dev 자동 배포 + Claude 사후 아키텍처 검증
- Claude 검증 보고서 커밋(`.claude/reports/**`만 변경)은 `paths-ignore`로 dev 배포를 트리거하지 않는다
- `main`은 배포 워크플로우 없음 — 프로덕션 배포 정책은 별도 정의 필요



## Language Conventions
- **Checkstyle 준수**: Naver checkstyle 규칙이 빌드에 강제됨. 수정 후 `./gradlew check` 로컬 통과 필수.
- **Checkstyle 주요 규칙**: Java 기본 들여쓰기는 공백 4칸, 연속 줄은 8칸(중첩 시 추가 들여쓰기 허용), 줄 길이는 120자 이내. 짧은 선언과 호출은 한 줄을 선호하고, 긴 메서드 체인과 인자별 구분이 중요한 호출은 줄바꿈을 유지한다. 체인의 점은 다음 줄 앞에, 쉼표는 앞줄 끝에 둔다. 와일드카드 import 허용(`AvoidStarImport`의 `allowClassImports=true`) — 같은 패키지의 import가 3개 이상이면 `*`로 합칠 수 있다, 상수(`static final`, ArchUnit `@ArchTest` 규칙 필드 포함)는 UPPER_SNAKE(`ConstantName`), 미사용·중복 import 금지. `.editorconfig`와 포맷터 설정(`framey-common/checkstyle/naver-*-formatter.xml`)도 같은 기준이다.
- **Lombok 사용**: `@Getter`, `@RequiredArgsConstructor` 등은 이미 허용 패턴. 단 `@Data`, `@Setter`는 사용하지 않는 것을 기본으로.
- **DI**: 생성자 주입 (`@RequiredArgsConstructor` + `final` 필드). 필드/세터 주입 금지.
- **주석/문서**: 짧은 명사형 `//` 한국어 주석을 허용한다(예: `// 토큰 재발급`). 블록 주석(`/* */`, `/** */`)은 쓰지 않으며 Checkstyle(`IllegalToken`)이 빌드와 커밋을 막는다.
- **주석 위생**: 미사용 코드(주석 처리된 코드, 쓰지 않는 import·필드·메서드·파라미터)는 남기지 않는다 — 필요하면 Git 이력에서 복원한다. `~한다`처럼 문장으로 풀어 쓴 AI 문체의 주석과 변경 이력·작업 맥락 주석은 쓰지 않는다. `pre-commit`은 새로 추가한 Java 줄에서 `다`로 끝나는 `//` 주석을 경고만 하고 커밋은 막지 않으며, PR에서는 CodeRabbit(`.coderabbit.yaml`의 `**/*.java` 지침)이 지적한다. SonarCloud는 현재 품질 프로필(`Sonar way core`)에 `java:S125`(주석 처리된 코드)·`S1068`/`S1481`/`S1172`(미사용 선언)가 없어 이를 잡지 못한다.
- **로그 이모지**: 스크립트·워크플로우 출력은 가독성이 필요한 곳에만 쓴다 — ➡️ 시작, ✅ 완료, 🔵 꼭 확인, 🟡 설정 누락·조건 불충족·사용자 조치 필요, 🟠 경고·변경 없음·검증 생략, 🔂 재시도, 🔴 실패. `::error::`/`::warning::` annotation에는 붙이지 않는다(줄 맨 앞이어야 해석된다).
- **응답 형식**: 컨트롤러 반환은 `ResponseEntity<SuccessResponse<T>>`. raw entity를 직접 노출하지 않음.
- **DTO**: Java Record 사용, Request/Response 분리. 인증된 사용자 정보는 `@AuthUser`로 주입.
- **API 문서**: Swagger/springdoc 어노테이션은 별도 문서화 인터페이스에 분리하여 Controller를 깔끔하게 유지한다.
- **예외 메시지**: `ErrorCode` enum의 한국어 메시지 사용 — 문자열 하드코딩 예외 메시지 지양.

## Fix-Feedback Loop
- 빌드/테스트/Checkstyle 실패 시 첫 번째 오류부터 분석한다.
- 실패 원인을 수정한 뒤 관련 검증을 재실행한다.
- 작업 범위 밖의 오류가 발생하면 임의로 다른 모듈을 수정하지 않는다.
- 반복되는 오류는 원인과 해결 방법을 결과 보고에 기록한다.

## Compounding Layer
- 반복적으로 발생하는 문제는 재사용 가능한 규칙으로 정리한다.
- CLAUDE.md 및 Skill 수정이 필요한 경우 변경안을 제안한다.
- 사용자 승인 없이 공통 규칙을 변경하지 않는다.
- 승인된 변경은 PR 리뷰를 통해 반영한다.
- 일회성 작업 맥락은 공통 규칙에 추가하지 않는다.
