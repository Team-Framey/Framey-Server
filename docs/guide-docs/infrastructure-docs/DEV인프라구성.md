# DEV 인프라·CI·배포 운영

> 작성일: 2026.12.20 <br>
> 작성자: [@young0311](https://github.com/young0311) <br>
> 현행화: 2026.12.30 — 회원·비회원 세션 인증 반영

`dev` 브랜치에 코드가 Push되면(PR 병합 포함) GitHub Actions가 CI를 다시 확인한 뒤 DEV 서버(AWS EC2 한 대)에 자동 배포한다. 변경 경로를 분석해 필요한 서비스만 다시 빌드·교체한다.

![FRAMEY DEV 인프라 구성](https://github.com/user-attachments/assets/67f07219-ac22-4266-946d-fb761cc00e71)

## 1. 전체 흐름과 관련 파일

| 단계 | 시점 | 도구 | 내용 |
| --- | --- | --- | --- |
| 1 | Commit | Pre-commit | 변경 모듈 Checkstyle만 검사 |
| 2 | Push | Pre-push | Checkstyle, 테스트, ArchUnit (테스트 인프라 자동 기동) |
| 3 | PR | PR CI, CodeRabbit, SonarCloud | 빌드·테스트·Docker 빌드·인프라 회귀 테스트 / 구현 정확성 리뷰 / Quality Gate |
| 4 | 병합 후 | DEV Deploy | `compile`(CI 재실행) → `deploy`(SSH 배포 + Discord 알림) |
| 5 | 병합 후 | Claude Architecture Review | 설계·아키텍처 사후 검토, 보고서·Issue 생성 (배포와 독립, 차단 아님) |
| 6 | Issue 해결 PR | Compound | `claude-review` Issue를 `Closes`로 연결한 PR만 기록 검증·배지 |

| 구분 | 경로 |
| --- | --- |
| PR CI / DEV Deploy | `.github/workflows/ci.yml` / `cd-dev.yml` |
| Claude 리뷰 / Compound | `.github/workflows/ai-architecture-review.yml` / `ai-compound.yml` / `ai-compound-badge.yml` |
| 자동화 스크립트 | `.github/scripts/{ci,cd,repository}`, `.github/scripts/ai/{review,compound}` |
| 배포 스크립트 | `framey-infrastructure/scripts/{deployment,rollback,maintenance,verification,lib}` |
| Compose | `framey-infrastructure/docker/{dev,local,test}/docker-compose-*.yml` |
| Nginx / Swagger / 인증서 | `framey-infrastructure/nginx/`, `swagger-dev/`, `systemd/framey-certbot-renew.{service,timer}` |
| 인프라 회귀 테스트 | `framey-infrastructure/tests/` |

## 2. DEV 인프라 구성

Compose 프로젝트는 셋이며 외부 Docker 네트워크 `framey-dev`를 공유한다(없으면 배포 스크립트가 생성).

| 프로젝트 | 구성 | 비고 |
| --- | --- | --- |
| `framey-dev` | Member 8081, Collage 8082, Archive 8083, Swagger UI 8080, Nginx 80/443 | 외부 진입점은 Nginx뿐 |
| `framey-dev-rabbitmq` | RabbitMQ (AMQP 5672 내부 전용, 관리 UI `127.0.0.1:15672`) | 앱과 독립 배포 |
| `framey-dev-redis` | Redis 7 (6379 내부 전용, 호스트 포트 없음, AOF, `noeviction`) | 앱과 독립 배포. member가 비회원 세션과 발급 횟수 제한에 사용한다 |

- PostgreSQL은 Compose 밖에 있으며 `DEV_DB_*`로 접속한다. 서비스는 Nginx → 앱(HTTP), 앱 → RabbitMQ(AMQP)로만 연결된다.
- 이미지는 EC2에서 직접 빌드한다(레지스트리 없음). Dockerfile은 JDK 빌드 → JRE 런타임 멀티스테이지이며 태그는 배포 SHA다. 외부 베이스 이미지는 digest로 고정한다.
- 환경변수는 Actions가 SSH 세션으로 넘기고 배포 스크립트의 셸에서 Compose `${...}`로 주입한다. 서버의 별도 env 파일은 읽지 않는다. 키는 `DEV_DB_*`, `DEV_RABBITMQ_*`, `DEV_REDIS_PASSWORD`, `DEV_INTERNAL_API_SECRET`, `DEV_JWT_PUBLIC_KEY`, `DEV_JWT_PRIVATE_KEY`, `DEV_HTTP_USER/PASSWORD`이다.
- collage·archive는 member의 내부 API로 회원·비회원 세션을 확인하므로 member가 응답하지 않으면 인증이 필요한 요청을 처리하지 못한다. 앱 Health 검증은 이를 확인하지 않는다. 소셜 로그인이 아직 없어 회원 토큰을 처음 발급하는 API는 없다.
- **세션 확인의 평문 HTTP는 DEV에 한해 정책 예외로 관리한다**: collage·archive는 member 내부 API(`http://member-dev:8081`)에 TLS 없이 `X-Internal-Secret`과 비회원 Bearer 토큰을 보낸다. 이 구간은 EC2 한 대의 `framey-dev` 네트워크 안에 있고 Nginx가 내부 API(`/internal/*`, `/api/v1/member/internal/*`, `/api/v1/visitor/internal/*`)를 외부에 연결하지 않아 예외로 둔다. 같은 네트워크의 컨테이너가 장악되거나 호스트 권한을 빼앗기면 노출될 수 있다.
  - 평문 HTTP는 `framey.auth.session-check.allow-insecure-http: true`(기본값 `false`)와 `allowed-insecure-hosts`에 호스트가 명시된 경우에만 허용된다. DEV는 `allowed-insecure-hosts: [member-dev]`로 대상을 제한한다.
  - `prod` 프로필에서 `allow-insecure-http`를 설정하거나 HTTPS가 아닌 base-url을 쓰면 애플리케이션 시작이 실패한다. 운영 환경이나 호스트를 넘는 구성에는 HTTPS 같은 암호화 채널을 먼저 정한다.
- DEV Profile: Swagger UI 비활성(통합 Swagger 사용), Actuator `health,info`, `ddl-auto: validate`, Flyway 사용. 앱 컨테이너는 UID 10001, `cap_drop=ALL`, `no-new-privileges`, 메모리 768MB 기본이다(`DEV_APP_MEMORY_LIMIT`, `DEV_APP_CPUS`).
- 마이그레이션: Entity 변경 시 같은 PR에 새 `V{n}` 파일을 추가하고, 병합된 파일은 수정하지 않으며, DEV DB에 수동 DDL을 적용하지 않는다. 누락하면 기동 후 Health 실패로 배포가 중단된다.

## 3. PR CI (`ci.yml`)

`dev`/`main` 대상 PR과 `workflow_call`(DEV Deploy가 `compile`로 재사용)에서 실행되며, `CI Required`가 아래 job을 집계한다(실패·취소·건너뜀이 하나라도 있으면 실패).

| Job | 내용 |
| --- | --- |
| `build` | Checkstyle, JUnit, ArchUnit, JaCoCo, SonarCloud Quality Gate (PostgreSQL·RabbitMQ·Redis 서비스 컨테이너) |
| `docker-build` | 3개 서비스를 DEV와 같은 Dockerfile·`.dockerignore`로 `docker build` (`out/` 제외 규칙이 소스를 빼먹는 문제를 잡는다) |
| `infrastructure` | `framey-infrastructure/tests` 회귀 테스트와 셸 문법 검사 |

- Gradle은 `gradle-with-retry.sh`로 실행하며 Maven/Gradle 저장소 HTTP 429일 때만 최대 3회 재시도한다. 컴파일·테스트 실패는 재시도하지 않는다.
- fork PR은 시크릿이 없어 Sonar와 테스트 결과 댓글만 생략한다.
- 같은 PR의 새 실행이 시작되면 이전 실행은 취소된다.
- 병합 가능 여부는 GitHub Ruleset의 필수 검사가 결정한다. AI 리뷰는 참고 자료이며 테스트·품질 검증을 대체하지 않는다.

### 검증 도구의 역할 분담

| 도구 | 시점 | 담당 | 담당하지 않는 것 |
| --- | --- | --- | --- |
| Checkstyle, ArchUnit, JUnit | PR CI | 기계적으로 검증되는 규칙 | 의미 판단 |
| SonarCloud | PR CI | 버그·취약점·미사용 선언·커버리지 게이트 | 설계 의도 |
| CodeRabbit | PR | 변경분의 구현 정확성·보안·주석 위생, Actions·스크립트·Compose 설정 오류 (`.coderabbit.yaml`의 `path_instructions`) | 스타일, 설계·아키텍처 판단 |
| Claude 사후 분석 | 병합 후 | 도메인 경계, 트랜잭션 의미, 이벤트·API 계약 호환성 | 위 도구가 이미 잡았거나 CI가 통과시킨 항목 |
| Claude Compound | PR 중 `@claude compound` | Issue 해결 기록 작성 | 소스·CI 설정 수정 |

## 4. DEV 배포

### 4-1 Actions 구성 (`cd-dev.yml`)

실행 화면에는 두 그룹만 보인다.

| 그룹 | 내용 |
| --- | --- |
| `compile` | `ci.yml` 재사용. 병합 SHA 기준으로 애플리케이션·Docker·인프라를 다시 검증 |
| `deploy` | CI 결과 확인 → SSH 호스트 지문 검증 → EC2에서 Dispatcher 실행 → Discord 알림 |

- CI가 실패하면 `deploy`는 배포 step을 건너뛰고 알림을 보낸 뒤 실패로 끝난다. 알림 step은 `continue-on-error`라 알림 실패가 배포 결과를 바꾸지 않는다.
- `concurrency: dev-deploy`(진행 중 배포는 취소하지 않음), job 60분 제한. `.claude/reports/**`만 바뀐 Push는 배포를 트리거하지 않는다.
- 필요한 설정: Secrets `DEV_EC2_HOST/USER/SSH_KEY/SSH_FINGERPRINT`, `DEV_DB_*`, `DEV_RABBITMQ_USER/PASSWORD`, `DEV_REDIS_PASSWORD`, `DEV_INTERNAL_API_SECRET`, `DEV_JWT_PUBLIC_KEY/PRIVATE_KEY`, `DEV_HTTP_USER/PASSWORD`, `DISCORD_DEPLOY_WEBHOOK_URL`(없으면 외부 전송만 생략), Variables `DEV_RABBITMQ_HOST/PORT`.

### 4-2 서버 실행 구조

| 주체 | 역할 |
| --- | --- |
| Dispatcher `/opt/framey/bin/deploy-dispatch.sh` | SHA 검증, `flock` 잠금(최대 20분), fetch, 대상이 `origin/dev` 이력인지 확인, 과거 SHA 생략, tracked 변경 시 중단, **Checkout 전** 이전 상태 확보, Checkout 후 Deploy Script 실행 |
| Deploy Script `deploy-dev.sh` | 변경 분석, 인프라 준비, 스냅샷, 빌드·교체, 검증, 성공 SHA 기록, 정리 |

- Dispatcher 사본은 저장소 밖이라 수정하면 서버에서 다시 복사해야 한다: `sudo cp framey-infrastructure/scripts/deployment/deploy-dispatch.sh /opt/framey/bin/ && sudo chmod +x /opt/framey/bin/deploy-dispatch.sh`. 사본이 저장소와 다르면 배포 때 경고하고, `DISPATCHER_VERSION_STRICT=true`면 중단한다.
- 잠금은 Dispatcher만 획득해 fd 9로 하위 스크립트(배포·롤백·정리)에 상속한다. 하위 스크립트는 환경변수 선언이 아니라 fd가 실제 점유 중인 Lock인지(`scripts/lib/deployment_lock.py`) 확인하고, 없으면 직접 획득한다.
- 상태 파일: `.git/framey-dev.lock`, `.git/framey-dev-success`(마지막 성공 SHA), `.git/framey-dev-rollback-pending`. `deploy-dev.sh`를 직접 실행하면 HEAD와 대상 SHA가 다를 때 차단된다.
- 로그는 `[시각] [단계] 메시지` 형식이며 단계별 상세 출력은 `.git/framey-dev-logs/{id}/`에 남는다.

### 4-3 변경 감지와 선택 배포

비교 기준은 마지막 성공 SHA와 대상 SHA의 `git diff --name-only`이며, 규칙은 `deploy-dev.sh`의 `case`에서 위에서부터 처음 맞는 것이 적용된다.

| 변경 경로 | 배포 대상 |
| --- | --- |
| `framey-application/{서비스}-service/*` | 해당 서비스 |
| `framey-common/checkstyle/*` | 없음 (공통 규칙보다 먼저 매칭) |
| `framey-common/*`, `framey-monitoring/*`, 루트 `build.gradle`·`settings.gradle`·`gradle.properties`·`gradle/*`·`gradlew*`·`.dockerignore` | Member, Collage, Archive |
| `framey-infrastructure/swagger-dev/*` / `nginx/*` | Swagger / Nginx |
| `framey-infrastructure/docker/dev/docker-compose-rabbitmq.yml` | RabbitMQ만 (`docker/dev/*`보다 먼저 매칭) |
| `framey-infrastructure/docker/dev/docker-compose-redis.yml` | Redis만 (`docker/dev/*`보다 먼저 매칭) |
| `framey-infrastructure/docker/dev/*`, `.github/workflows/cd-dev.yml` | 앱 3개 + Swagger + Nginx |
| `.github/*`, `.claude/*`, `docs/**`, `*.md`, `.githooks/*`, `docker/local/*`, `scripts/*`, `systemd/*`, `tests/*` 등 | 없음 (이미지에 영향 없음, 필요하면 `FORCE_FULL=true`) |
| 어떤 규칙에도 없는 파일 | 경고 후 전체 배포 → 새 디렉터리를 추가하면 규칙도 함께 추가 |

- 전체 배포(앱 3개 + Swagger + Nginx + RabbitMQ + Redis): `FORCE_FULL=true`, 성공 SHA 유실, 비선형 이력, dirty 표식이나 롤백 pending 마커가 있을 때.
- 서비스는 기본 순차 빌드(`DEV_BUILD_PARALLELISM=1`)로 Gradle 메모리 피크를 낮추고, `docker compose up -d --no-build --no-deps`로 선택한 서비스만 교체한다. Blue/Green은 없어 교체 중 해당 서비스 요청이 잠시 끊길 수 있다.

### 4-4 실행 순서와 검증

1. `framey-dev` 네트워크 확인, Compose 설정과 필수 환경변수 검증(RabbitMQ 4개, `DEV_REDIS_PASSWORD`, 앱 배포 시 DB 3개와 `DEV_INTERNAL_API_SECRET`·`DEV_JWT_PUBLIC_KEY`·`DEV_JWT_PRIVATE_KEY`), 인증 파일(`/etc/framey/dev.htpasswd`) 확인
2. 롤백 스냅샷 생성
3. RabbitMQ 기동·`healthy` 확인·계정 검증(`rabbitmqctl authenticate_user`), 이어서 Redis 기동·`healthy` 확인·인증 검증 — 앱이 뜨기 전에 매번 실행
4. 앱·Swagger 빌드와 교체 → 앱 `/actuator/health` 최상위 `"UP"` 폴링
5. Nginx 변경 시 임시 컨테이너에서 `nginx -t` 통과 후 `--force-recreate`(단일 파일 bind mount는 checkout으로 inode가 바뀌면 이전 설정을 계속 볼 수 있음), 이후 `nginx -t` + reload
6. Nginx `/health`, Swagger, 외부 HTTPS(`https://dev-swagger.framey.kr/`), 인증 없는 요청 401, OpenAPI 구조, `X-Trace-Id` 전달과 access log 기록, member 런타임 설정(Outbox) 검증
7. RabbitMQ가 바뀐 배포는 교체하지 않은 앱의 Health를, Redis가 바뀐 배포는 교체하지 않은 member의 Health를 추가 확인
8. 모두 통과하면 성공 SHA 기록, 오래된 스냅샷·로그·미사용 Docker 리소스 정리 (정리 실패는 배포 결과에 영향 없음)

- Compose `healthcheck`: 앱 `/actuator/health`, Swagger `:8080/`, Nginx `/health`, RabbitMQ `check_running`, Redis `redis-cli ping`. Health·OpenAPI 검증은 기동과 접근 가능 여부만 보며 기능 정상 동작을 보장하지 않는다.
- Nginx: Swagger UI와 `/api-docs/*`에 Basic Auth, `/api/v1/{members,visitor,collages,archives}`는 Bearer 토큰을 받기 위해 Basic Auth 없이 앱 인증만 적용(비회원 토큰 발급 `/api/v1/visitor/auth`는 공개하고 IP별 횟수를 제한한다. 회원 토큰 재발급 `/api/v1/members/auth/reissue`는 Access Token 없이 호출하며 Refresh Token으로 확인한다. 서비스 간 API `/api/v1/visitor/internal/**`는 외부 요청에 404를 반환한다), `/health`와 HTTP ACME 경로는 인증 없음, `server_tokens off`. `X-Trace-Id`는 `^[A-Za-z0-9_-]{1,64}$`만 이어받고 아니면 `$request_id`를 쓰며 응답 헤더는 Nginx가 한 번만 내려준다. 설정 파일은 `default.conf`(HTTPS)와 `bootstrap.conf`(인증서 없는 초기 환경용 HTTP 전용).
- 인증서: 호스트 certbot + systemd timer(하루 2회, deploy-hook으로 nginx reload). 서버 최초 설정: `sudo cp framey-infrastructure/systemd/framey-certbot-renew.{service,timer} /etc/systemd/system/` 후 `sudo systemctl daemon-reload && sudo systemctl enable --now framey-certbot-renew.timer`.
- 통합 Swagger: `swagger-dev/swagger-config.json`의 `urls`가 Nginx `/api-docs/{member,collage,archive}`(→ 각 서비스 `/v3/api-docs`)를 가리킨다. 서비스를 추가·변경하면 `urls`, Nginx 라우팅, 이름·포트, OpenAPI `servers` URL을 함께 맞춘다.

## 5. RabbitMQ

- 앱과 별도 프로젝트라 앱만 배포해도 재생성되지 않고, RabbitMQ만 바뀌면 앱은 교체되지 않는다. 데이터는 볼륨 `framey-dev-rabbitmq_framey-rabbitmq-data`에 있으며 삭제하면 설정과 메시지가 사라진다.
- `RABBITMQ_DEFAULT_USER/PASS`는 볼륨이 비어 있는 첫 기동에만 적용된다. 계정이 다르면 배포의 계정 검증 단계에서 앱 교체 전에 중단된다.
- 계정 변경 절차:
  1. 볼륨을 유지한 채 브로커 계정을 바꾼다. 비밀번호는 명령줄에 쓰지 않고 `read -s`로 받는다.

     ```bash
     read -rsp 'New RabbitMQ password: ' NEW_RABBITMQ_PASSWORD; echo
     docker exec -e NEW_RABBITMQ_PASSWORD="$NEW_RABBITMQ_PASSWORD" framey-dev-rabbitmq \
       sh -c 'rabbitmqctl change_password <user> "$NEW_RABBITMQ_PASSWORD"'
     unset NEW_RABBITMQ_PASSWORD
     ```

  2. GitHub Secrets의 `DEV_RABBITMQ_*`를 바꾼다.
  3. 서버 셸에 `DEV_DB_*`, `DEV_RABBITMQ_*`를 새 값으로 export한 뒤 전체 배포한다. 일부 서비스만 배포하면 나머지가 이전 계정으로 연결해 실패하고 계정 검증은 이를 잡지 못한다. 현재 workflow에는 `workflow_dispatch`가 없어 수동으로 실행한다.

     ```bash
     git fetch origin dev
     FORCE_FULL=true /opt/framey/bin/deploy-dispatch.sh "$(git rev-parse origin/dev)"
     ```

     `FORCE_FULL=true`는 같은 성공 SHA의 재배포용이며 과거 버전 롤백 수단이 아니다(과거 SHA는 거절된다).

## 6. 실패 처리와 롤백

- 실패하면 대상 SHA·종료 코드·`docker compose ps -a`·최근 로그를 출력하고 중단하며 성공 SHA는 갱신하지 않는다. 다음 배포가 누적 diff로 대상을 다시 계산하지만 실제 컨테이너 상태가 이전 성공 배포와 같다는 뜻은 아니다. 되돌린 변경은 선택 배포로 복구되지 않을 수 있으니 상태를 확인하고 `FORCE_FULL=true`로 전체 배포한다.
- **스냅샷**: 앱 배포 전 `snapshot-dev.py`가 5개 서비스의 실제 image ID를 `framey-rollback/{service}:{snapshot-id}`로 태깅하고 환경변수·Nginx 설정·이전 Compose를 `.git/framey-dev-rollbacks/{sha}-{시각}-{n}/`(0700/0600, 시크릿 포함이라 게시 금지)에 저장한다.
  - Dispatcher가 Checkout 전에 확보한 이전 Compose·Nginx 설정을 쓴다. **마지막 성공 SHA가 현재 HEAD일 때만** 확보하며(`PREVIOUS_DEPLOYMENT_SHA`가 BASE와 일치), 아니면 스냅샷을 만들지 않고 경고 후 넘어간다. 5개 서비스가 모두 담긴 완전한 스냅샷만 롤백에 쓴다.
- **수동 롤백**(EC2): `ROLLBACK_SCHEMA_COMPATIBLE=true bash framey-infrastructure/scripts/rollback/rollback-dev.sh /home/ec2-user/Framey-Server/.git/framey-dev-rollbacks/<snapshot-id>`. 이미지 태그·ID를 먼저 검증하고 `--no-build --pull never`로 복원하며 성공 SHA는 바꾸지 않는다. 시작 시 pending 마커를 남겨 다음 배포를 전체 배포로 만든다.
- **자동 롤백은 기본 OFF**다. DB 호환성을 검토한 배포에만 `AUTO_ROLLBACK=true`와 `ROLLBACK_SCHEMA_COMPATIBLE=true`를 함께 지정한다. 복구해도 Actions 결과는 실패로 남는다.
- **시크릿 주의**: 스냅샷은 당시 환경변수를 그대로 보관한다. JWT 키나 `DEV_INTERNAL_API_SECRET`을 교체한 뒤 그 전 스냅샷으로 롤백하면 이전 값이 다시 적용되므로, 교체 사유가 유출이라면 그 스냅샷을 쓰지 않는다.
- **복원하지 않는 것**: RabbitMQ(이미지·계정·볼륨·메시지), Redis(이미지·볼륨·데이터)와 DB 스키마. 롤백은 RabbitMQ가 healthy일 때만 진행하고, 적용된 마이그레이션은 되돌리지 않으므로 비호환 마이그레이션은 forward fix가 원칙이다. 인증 적용 전 스냅샷으로 롤백하면 이전 Nginx에 인증이 없어 접근 제한 검증이 실패할 수 있다.
- **비회원 세션 주의**: 비회원 세션 도입 전 버전으로 롤백하면 이미 발급한 비회원 토큰을 검증할 수 없다. 호환 버전을 다시 배포하면 만료되지 않은 세션은 다시 쓸 수 있고, 마지막 이용 후 30분이 지난 비회원은 토큰을 새로 발급받아야 하며 비회원 식별자도 바뀐다. 롤백 성공 여부와 별도로 비회원 인증 동작을 확인한다.

### 보존 정책

| 대상 | 위치 | 보존 |
| --- | --- | --- |
| 배포 로그(성공/실패) | `.git/framey-dev-logs/` | 7일·20개 / 30일·50개 (종료 기록 없는 로그는 24시간 보호 후 실패 취급) |
| 롤백 스냅샷 | `.git/framey-dev-rollbacks/` | 최근 3개(`ROLLBACK_KEEP`, 최소 2) + pending·현재 스냅샷 |
| 앱·Swagger SHA 이미지 | Docker | 현재·실행 중·스냅샷이 참조하는 것 외 오래된 SHA 태그 제거 (`prune-sha-images.py`) |
| 미사용 Docker 리소스 | 배포 성공 후 | dangling 이미지, 72시간 지난 BuildKit 캐시 |
| 컨테이너 / 앱 파일 로그 | Docker local driver / `logs/` | 10MB × 5 / 14일·200MB |

스냅샷 정리는 이미지와 파일 삭제가 원자적이지 않아 `.pruning-{id}`로 rename → 이미지 태그 제거 → 디렉터리 삭제 순서로 하며 중단되면 다음 배포가 이어서 마무리한다. 수동 확인은 `prune-dev-rollbacks.py --root .git/framey-dev-rollbacks --keep 3 --dry-run`. 보존 값은 `LOG_*`, `ROLLBACK_KEEP`, `DOCKER_BUILD_CACHE_RETENTION` 환경변수로 조정한다.

## 7. Claude 사후 리뷰와 Compound

### Architecture Review (`ai-architecture-review.yml`)

- 병합된 PR의 `merge_commit_sha` 기준으로 분석한다. 분석 지침(`pr-verify.md`, `CLAUDE.md`, `SKILL.md`)과 준비 스크립트는 병합 직전 base 커밋(`merge^1`)에서 가져와 PR이 자기 분석을 유리하게 바꾸지 못하게 한다.
- 4개 job: `gate`(문서·이미지만 바뀐 PR은 생략) → `analyze`(Claude 분석, read 권한) → `publish-report`(GitHub App 토큰으로 `.claude/reports/pr-N-review.md`를 dev에 커밋) / `publish-issues`(중복 제거 후 Issue 게시).
- `validate-issues.py`가 `files`와 `evidence`(`path`/`line`/`snippet`)를 병합 SHA 기준으로 검증하고 맞지 않는 Issue는 `issues-rejected.json`으로 보낸다. critical/major는 근거가 없으면 실패한다.
- 설정: `CLAUDE_REVIEW_MODEL`/`CLAUDE_COMPOUND_MODEL`(기본 `claude-haiku-4-5`), `CLAUDE_REVIEW_MAX_TURNS`(40), `CLAUDE_COMPOUND_MAX_TURNS`(25), `CLAUDE_REVIEW_DIFF_MAX_BYTES/_MAX_FILE_BYTES/_MAX_FILES`(200000/40000/150), `CLAUDE_REVIEW_SKIP_DOCS_ONLY`(true). 시크릿은 `ANTHROPIC_API_KEY`, `REPORT_APP_ID`, `REPORT_APP_PRIVATE_KEY`. 모든 AI job에 `timeout-minutes`가 있다.

### Compound (`ai-compound.yml`, `ai-compound-badge.yml`)

- 대상은 `claude-review` 라벨 Issue를 `Closes`로 연결한 PR뿐이다(그 외·fork는 not-applicable). Plan(`docs/claude-review-docs/plans`)·Solution(`docs/claude-review-docs/solutions`)·`applied_to` 규칙 갱신이 같은 PR에 있어야 pass다.
- 검증 스크립트는 base 체크아웃에서 실행하고 PR 체크아웃은 데이터로만 읽는다. 내용 동일 이동(R100)은 문서 영역 안의 이동일 때만 증빙에서 제외한다.
- 배지는 pass면 PR 본문에 삽입, fail/not-applicable이면 제거(멱등)하고 fail이면 체크를 실패시킨다. **병합 차단은 Ruleset에서 `Compound Badge`를 필수로 지정해야 적용된다.**
- `@claude compound`는 `generate`(읽기 전용, Claude 실행)와 `publish`(경로 재검증 후 커밋·push)로 권한을 나눈다. push는 `COMPOUND_PUSH_TOKEN`(contents 쓰기)만 쓰며 없으면 Claude 호출 전에 PR 댓글로 안내하고 실패한다(기본 토큰으로 push하면 PR CI가 재실행되지 않아 폴백하지 않는다).

## 8. GitHub 설정 (관리자 작업)

- Ruleset 필수 검사를 `build` → `CI Required`로 바꾼다(새 PR에서 `CI Required`가 생성·성공하는지 먼저 확인). `main`에도 같은 규칙을 둔다. Compound 병합 차단이 필요하면 `Compound Badge`도 필수로 지정한다. 재조회: `bash .github/scripts/repository/audit-rulesets.sh`(읽기 전용, `CI Required` 누락 시 종료 코드 1).
- 보고서 Bot은 Ruleset Bypass로 dev에 직접 push한다. Bypass를 제거하려면 보고서 전용 브랜치/PR 방식으로 먼저 전환한다. 임의 사용자·관리자 role 전체에 Bypass를 주지 않는다.
- 현재 단계에서는 `.github/CODEOWNERS`를 두지 않으며 Ruleset의 "Require review from Code Owners"도 끈다. 팀원 리뷰를 도입할 때 도메인별 오너를 규칙마다 2명 이상으로 정하고 함께 켠다.
- `DEV_EC2_SSH_FINGERPRINT`는 서버에서 신뢰할 수 있는 경로로 확인한 host key의 `SHA256:...` 값이며 형식이 틀리면 배포 전에 거부한다.
- HTTPS Basic Auth 파일(`/etc/framey/dev.htpasswd`, `sudo htpasswd -cB`)과 Secrets `DEV_HTTP_USER/PASSWORD`는 **첫 적용 전에 먼저 준비**한다. 누락되면 앱 컨테이너 변경 전에 배포가 중단된다. 이 인증은 DEV 공통 접근 장벽이며 서비스의 사용자 인증을 대신하지 않는다.
- Dependabot이 Actions·Gradle·Docker 업데이트를 월간 확인해 minor/patch만 그룹 PR 하나로 올린다(major, Spring Boot·Spring BOM 계열, `eclipse-temurin` 이미지는 수동 관리, 보안 업데이트는 별도 PR). Dependabot PR은 저장소 Secrets를 받지 못하므로 병합 후 Claude Review는 실행하지 않는다. digest 고정은 재현성을 위한 것이라 보안 패치는 Dependabot PR로 반영한다.

## 9. 로컬 테스트와 Hooks

- Gradle `Test` 태스크는 외부 `TEST_*` env를 우선하고 없으면 로컬 기본값(DB `localhost:5434/framey_test`, RabbitMQ `localhost:5673`, Redis `localhost:6380`, DB·RabbitMQ 계정 `test`/`test12345`)을 주입한다. IDE에서 Gradle을 거치지 않고 실행하면 같은 env를 실행 구성에 넣는다. 테스트 전용 값을 DEV 자격증명으로 재사용하지 않는다.
- pre-commit은 staged Java가 속한 모듈의 Checkstyle만 실행한다. pre-push는 로컬 테스트 DB·RabbitMQ·Redis(`localhost:6380`)를 `--wait`로 기동하고(`TEST_INFRA_MODE=external`이면 TEST 접속값 전체 필요), 작업 트리가 깨끗하고 push 대상이 HEAD일 때만 진행한다. `dev`/`main`은 `clean check`, 그 외 브랜치는 `check`다.
- 인프라 회귀 테스트: `python3 -B -m unittest discover -s framey-infrastructure/tests -p 'test_*.py'`. Compound 테스트는 PyYAML이 필요해 없으면 건너뛰며 CI(ubuntu)에서는 실행된다.
- `framey-env/{local,test,dev}.env.example`만 추적하고 실제 env 파일은 제외한다. 예시에 실제 비밀번호·주소·Webhook·키를 넣지 않는다.

## 10. 로그 이모지 규칙

스크립트·워크플로우 출력은 가독성이 필요한 곳에만 아래 이모지를 쓴다. 이모지가 없어도 되는 줄에는 붙이지 않는다.

| 이모지 | 의미 |
| --- | --- |
| ➡️ | 작업 시작 |
| ✅ | 작업 완료 |
| 🔵 | 꼭 확인해야 하는 정보 |
| 🟡 | 설정 누락, 실행 조건 불충족, 사용자 조치 필요 |
| 🟠 | 경고, 변경 사항 없음, 검증 생략 |
| 🔂 | 재시도 |
| 🔴 | 실패 |

GitHub Actions annotation(`::error::`, `::warning::`)은 줄 맨 앞에서 시작해야 해석되므로 이모지를 붙이지 않는다.

## 11. 문제 확인표

| 증상 | 확인 사항 |
| --- | --- |
| 환경변수 검증 단계에서 중단 | Secrets/Variables의 `DEV_DB_*`, `DEV_RABBITMQ_*`, `DEV_REDIS_PASSWORD`, `DEV_INTERNAL_API_SECRET`, `DEV_JWT_*`, `DEV_HTTP_*` 등록 여부 |
| Redis 인증 검증 실패 | 실행 중인 컨테이너의 비밀번호와 `DEV_REDIS_PASSWORD` 불일치 |
| 앱 기동 후 Health 실패 | 해당 서비스 로그, Flyway `V{n}` 누락 또는 `validate` 실패 |
| RabbitMQ 계정 검증 실패 | 볼륨의 기존 계정과 `DEV_RABBITMQ_USER/PASSWORD` 불일치 → 5절 절차 |
| Nginx 변경 후 중단 | `nginx -t` 실패 → `default.conf` 문법, 인증서·htpasswd 경로 |
| 변경했는데 배포가 안 됨 | "배포 없음" 규칙이거나 매핑되지 않은 경로(경고 로그 확인) |
| Dispatcher 수정이 반영 안 됨 | 서버 `/opt/framey/bin/deploy-dispatch.sh` 사본 갱신 |
| "tracked 변경"으로 중단 | EC2 저장소의 tracked 파일 수정 여부 |
| 이미 배포된 커밋이라 생략 | 정상. 강제는 `FORCE_FULL=true` |
| 롤백 스냅샷이 안 생김 | 마지막 성공 SHA가 현재 HEAD와 다름(경고 로그) |
