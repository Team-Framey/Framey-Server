# 보관함 구현 실행 보고

- 0단계부터 5단계 A, 6단계 마무리까지 모두 끝냈다. 멈춘 단계는 없다. 5단계 B(이벤트 구독)는 지시대로 하지 않았다.
- 로컬 커밋 8개. push와 PR 생성은 하지 않았다. 작업 폴더는 깨끗하다(`docs/plans/`는 Git 추적 제외).
- `./gradlew check` 전체 통과(archive 142건 포함, 실패 0). 동시 저장 테스트 10회 반복도 모두 통과했다.
- 실제 S3에는 한 번도 연결하지 않았다. S3 동작은 mock과 로컬 서명으로만 확인했다.
- **병합 전에 꼭 할 일**: GitHub Variables `DEV_S3_BUCKET`·`DEV_S3_REGION` 등록, 버킷과 IAM Role 준비. 없으면 dev 배포가 env 검증 단계에서 멈춘다.

## 1. 끝낸 단계와 커밋

| 단계 | 커밋 |
|---|---|
| 0. 준비 | `023e29b chore: 로컬 작업 계획 폴더를 Git 추적에서 제외` |
| 1. S3 연동 | `2352c62 feat: 보관함 이미지 S3 저장소 연동`, `1995f77 ci: 보관함 S3 환경 변수를 DEV 배포에 추가` |
| 2. 목록·상세 API | `b5a0006 feat: 보관함 목록·상세 조회 API 구현` |
| 3. 업로드 주소·저장 API | `477a6d5 feat: 보관함 업로드 주소 발급 API 구현`, `8972006 feat: 보관함 저장·교체 API 구현` |
| 4. 삭제 API | `dad954d feat: 보관함 삭제 API 구현` |
| 5-A. 탈퇴 회원 파기 | `780a510 feat: 탈퇴 회원 보관함 파기 처리 구현` |
| 6. 마무리 | 커밋 없음(이 보고서는 Git 추적 제외 폴더에 있다) |

- 3단계를 두 커밋으로 나누려고, 첫 커밋에는 Controller·ApiDocs에서 저장 메서드를 뺀 상태를 넣었다. 저장 관련 파일을 잠시 작업 폴더 밖으로 옮긴 상태에서 `archive-service:check`가 통과하는 것을 확인하고 커밋한 뒤 원래대로 되돌렸다. 두 커밋 모두 단독으로 빌드된다.
- 모든 커밋은 pre-commit 훅(Checkstyle)을 통과했다. `--no-verify`는 쓰지 않았다.

## 2. 실행한 검증과 결과

### 통과
| 명령 | 시점 | 결과 |
|---|---|---|
| `docker compose -f framey-infrastructure/docker/test/docker-compose-test.yml --env-file framey-env/test.env.example up -d --wait` | 0단계 | PostgreSQL·RabbitMQ·Redis 모두 healthy. 컨테이너는 켜 둔 상태다 |
| `./gradlew :framey-application:archive-service:check` | 0단계(변경 전) | 통과 |
| 같은 명령 | 1·2·3·4·5-A단계 끝 | 매번 통과 |
| `./gradlew check` | 6단계 | 통과. archive 142, member 50, collage 16, framey-messaging 60, framey-security 37, framey-web 34, framey-monitoring 18, exception·jpa·redis 각 1건. 실패·오류·skip 0. archive 테스트는 직전 실행과 입력이 같아 Gradle이 UP-TO-DATE로 재사용했다(직전 실행은 같은 코드에서 142건 통과) |
| `./gradlew :framey-application:archive-service:test --rerun --tests "*ArchiveSaveIntegrationTest" --tests "*ArchiveCapacityIntegrationTest"` × 10 | 3단계 | 10회 모두 통과 |
| `--rerun --tests "*ArchiveDeleteIntegrationTest"` × 3 | 4단계 | 3회 모두 통과(테스트 안에서 삭제·교체 동시 실행을 10라운드씩) |
| `docker build -f framey-application/archive-service/Dockerfile .` | 6단계 | 성공(CI의 docker-build와 같은 컨텍스트). 확인용 이미지는 지웠다 |
| 인프라 Python 테스트 | 1단계 | 아래 "다른 환경에서 실행" 참고 |

### 다른 환경에서 실행
- 이 PC에는 Python이 없다(`python`이 Microsoft Store 별칭뿐). 그래서 `python:3.12` Docker 컨테이너(Linux)에 작업 폴더를 복사해 `python -m unittest discover -s framey-infrastructure/tests -p "test_*.py"`를 실행했다 → **110건 OK(skip 8)**. 새로 추가한 `test_missing_s3_settings_stop_deployment`는 구현 전에 2건(subTest) 실패하는 것을 먼저 확인했다.
- **Windows 네이티브로는 실행하지 못했다.** CI에서 다시 확인할 항목이다.

### 확인용으로 일부러 실패시킨 것
- 동시성 테스트가 실제로 충돌을 일으키는지 보려고 `ArchiveRecorder`의 반복 횟수를 잠시 5 → 1로 바꿔 실행했다. 동시 저장 테스트 3건이 실패했고, 바로 5로 되돌렸다(되돌린 상태를 diff로 확인).

### 실행하지 못한 것
- 실제 AWS S3 연동(버킷이 없고 연결하지 말라는 지시). presigned URL로 실제 업로드, CopyObject 후 Content-Type 유지, 권한 부족 시 403/404 구분은 검증되지 않았다.
- 앱을 띄워 실제 Swagger 화면을 보는 확인. 대신 MockMvc로 `/v3/api-docs`에 경로와 오류 코드 예시가 나오는지 테스트했다.
- 5단계 B의 RabbitMQ 테스트(범위 밖).

### 테스트 작성 순서
- 2·3·4·5-A단계는 테스트를 먼저 작성하고 컴파일 실패를 확인한 뒤 구현했다.
- 1단계 S3 테스트는 구현과 같은 차례에 작성했고, 첫 실행은 import 오류로 컴파일이 실패했다. "테스트만 있고 구현은 없는 상태의 실패"는 따로 확인하지 않았다. 인프라 Python 테스트는 실패를 먼저 확인했다.

## 3. 스스로 정한 것과 이유

| 항목 | 정한 것 | 이유 |
|---|---|---|
| AWS SDK 제외 모듈 | `apache-client` 대신 `apache5-client`, 그리고 `netty-nio-client`를 제외 | 2.61.7의 `s3`는 이 두 모듈을 끌어온다(`dependencies`·`dependencyInsight`로 확인). 문서의 `apache-client`는 이 버전에 없다. 남는 HTTP 클라이언트는 `url-connection-client` 하나다 |
| S3 일괄 삭제의 개별 오류 | 200 응답 본문에 오류가 있으면 `[ARCHIVE_S3_DELETE_PARTIAL_FAILURE]` ERROR 로그 + `BusinessException(CM-007)` | 호출하는 쪽의 처리(커밋 후 삭제는 로그만, 파기는 예외로 재시도)가 503과 같다. 개별 오류 코드로 원인을 구분하지 않았다 |
| 접두어 삭제 검증 | 비었거나 `/`로 끝나지 않는 것에 더해 `/`로 시작하는 것도 거부 | `/`만 넘기면 버킷 전체가 대상이 될 수 있다 |
| 클라이언트 설정 | 자격 증명은 `DefaultCredentialsProvider` 빈 하나를 `S3Client`·`S3Presigner`가 함께 쓴다. `S3Client`는 체크섬 계산·검증을 `WHEN_REQUIRED`로 둔다 | 서명된 헤더가 `content-length;content-type;host`뿐이고 URL에 checksum이 없는 것을 테스트로 고정했다. 시간 제한은 연결 2s, 소켓 5s만 두고 API 호출 전체 제한은 두지 않았다 |
| 설정 클래스 이름 | 문서대로 `S3Configuration` | AWS SDK에도 같은 이름의 클래스가 있지만 import하지 않아 충돌하지 않는다 |
| 목록 `size` 검증 | Controller가 아니라 Service 입력 record(`GetArchivePageCommand`)의 `@Min(1) @Max(50)` + `@Validated` | CLAUDE.md "Service 입력의 필수값·형식은 입력 record 어노테이션". 실패는 `ConstraintViolationException` → 400 CM-005 |
| 업로드 주소 발급 응답 | 200 `SC-001` | DB에 저장하는 자원이 아니라 201을 쓰지 않았다 |
| 저장 응답 코드 | 신규 201 `SC-002`, 교체·재시도·이전 요청 모두 200 `SC-001` | 문서의 "신규 201, 교체 200"을 따르고, 200끼리는 앱이 구분할 필요가 없도록 같은 코드로 뒀다 |
| 내부 오류 코드 추가 | `ARCHIVE-006 RECORDED_ARCHIVE_MISSING`(INTERNAL_SERVER_ERROR) | INSERT 1건 성공 직후 잠금 조회가 비면 서버 결함이다. CLAUDE.md는 `IllegalStateException` 메시지에 ErrorCode 메시지를 쓰라고 한다. 응답은 CM-003으로 숨겨진다 |
| 복사 전 확인 | 같은 `uploadId`(ALREADY_SAVED)뿐 아니라 더 늦은 발급 시각이 이미 저장된 경우(STALE)도 복사 전에 확인해 임시 파일만 지우고 반환 | 불필요한 복사를 줄인다. 기록 중에 생기는 STALE은 문서 표대로 임시+복사 파일을 지운다 |
| 칸이 없을 때 재확인 | 빈 칸이 없으면 바로 `ARCHIVE_FULL`을 던지지 않고 `(회원, 작업)` 행을 잠금 조회로 한 번 더 본다 | 첫 잠금 조회 뒤에 같은 `uploadId`의 다른 요청이 커밋해 칸이 찬 경우, FULL로 처리하면 그 요청이 저장한 파일(같은 키)을 지우게 된다 |
| `uploadId` 형식 | `^\d{1,18}-{소문자 UUID}$`만 허용 | 19자리 이상은 long 범위를 넘을 수 있고, 대문자 UUID를 받으면 같은 업로드가 다른 키가 된다 |
| 업로드 주소 발급의 트랜잭션 | 열지 않음 | 서명 중 자격 증명 조회(EC2 Role)가 네트워크를 탈 수 있다. 용량 확인 조회는 Spring Data 기본 트랜잭션으로 각각 실행된다 |
| 이미지 형식 비교 | `image/jpeg`, `image/png`와 대소문자까지 정확히 같아야 함 | 서명에 들어간 Content-Type과 S3가 돌려주는 값이 같으므로 정규화하지 않았다 |
| 실패한 저장의 임시 파일 | `UPLOADED_IMAGE_NOT_FOUND`·`INVALID_IMAGE`에서는 지우지 않음 | 문서 표의 "그 밖의 예외 → 없음". 수명 주기 규칙이 1일 후 지운다 |
| 파기 서비스 반환값 | `PurgeResult(alreadyProcessed, deletedArchives)` | 5단계 B의 Handler가 로그를 남길 때 쓰도록 했다 |
| 같은 파기 이벤트 재수신 | S3 접두어 삭제는 다시 실행하고 DB 단계만 건너뜀 | 문서 순서(S3 → DB) 그대로다. S3 삭제는 여러 번 해도 결과가 같다 |
| 처리 기록 저장 | 엔티티 없이 `JdbcClient`로 `ON CONFLICT (event_id) DO NOTHING` | 조회하지 않는 기록 테이블이라 엔티티가 필요 없다. JPA 트랜잭션에 함께 참여하는 것을 통합 테스트(S3 실패 시 기록 없음, 중복 시 건너뜀)로 확인했다 |
| 테스트 구조 | `support/ArchiveApiTestSupport`(인증·저장소 mock)를 API·통합 테스트가 상속. 2단계 문서의 `ArchiveControllerIntegrationTest`는 기능별로 `ArchiveQuery/Upload/Save/DeleteApiIntegrationTest`로 나눴다 | 같은 mock 구성을 쓰면 Spring 테스트 컨텍스트가 재사용된다 |
| 문서 수정 | `docs/guide-docs/infrastructure-docs/DEV인프라구성.md`의 필수 env 목록 3곳에 `DEV_S3_*` 추가 | 1단계 문서의 "문서가 필수 변수 목록을 따로 들고 있으면 같은 자리를 맞춘다". `CLAUDE.md`는 고치지 않았다(아래 제안) |

## 4. 꼭 확인할 코드 위치

경로 앞부분 `framey-application/archive-service/src/main/java/framey/archive/`는 생략한다.

### 동시 저장
- `application/service/ArchiveRecorder.java:38` `record` — 잠금 조회 → 빈 칸 → `ON CONFLICT DO NOTHING` INSERT를 5번까지 반복(39행). 칸이 없을 때 재확인은 45행, INSERT 후 잠금 재조회는 50행
- `ArchiveRecorder.java:85` `applyTo` — ALREADY_SAVED(같은 키) → STALE(이전 발급 시각) → REPLACED 순서
- `infrastructure/persistence/query/CollageArchiveQueries.java:25` 빈 칸 쿼리(`generate_series(1, 100)`), `:34` INSERT(대상 없는 `ON CONFLICT`라 두 유니크 제약 모두에 걸린다)
- `infrastructure/persistence/CollageArchiveJpaRepository.java`의 `findForUpdate`·`findByIdForUpdate`(`PESSIMISTIC_WRITE`)

### 이미지 정리
- `application/service/ArchiveSaveService.java:42` `save` — 복사 전 확인(48행), `ARCHIVE_FULL`일 때만 지우는 catch(64행), 결과별 삭제 대상 `leftovers`(97행), 실패를 로그로만 남기는 `deleteQuietly`(106행)
- `application/service/ArchiveDeleteService.java:21` — DB 커밋 후 파일 삭제, 실패는 `[ARCHIVE_IMAGE_DELETE_FAILED]` 로그
- `infrastructure/storage/S3ArchiveImageStorage.java:102` `deleteByPrefix`, `:121` 개별 오류 확인, `:147` 예외 변환(연결 실패·5xx → CM-007, 그 밖은 그대로)

### 트랜잭션 경계
- 트랜잭션 없음: `ArchiveSaveService`, `ArchiveUploadService`, `ArchiveDeleteService`, `ArchivePurgeService` (S3 호출 담당)
- `@Transactional`: `ArchiveRecorder`의 `record`(37행), `delete`(62행), `purge`(73행) — DB만
- `ArchiveQueryService`는 2단계 문서대로 `@Transactional(readOnly = true)`인데, 그 안에서 조회 주소를 서명한다. 서명은 로컬 계산이지만 자격 증명이 만료돼 새로 받을 때는 EC2 메타데이터를 호출할 수 있다. 문제가 되면 클래스의 트랜잭션을 빼도 조회는 Spring Data 기본 트랜잭션으로 동작한다
- 테스트로 고정: `ArchiveSaveIntegrationTest.callsStorageOutsideTransaction`

## 5. 팀원·iOS·PM에게 확인할 것

### 백엔드 팀원
- **dev 배포 설정**: GitHub Variables `DEV_S3_BUCKET`, `DEV_S3_REGION` 등록, 비공개 버킷·`uploads/` 1일 만료 규칙, EC2 IAM Role 권한(`uploads/*`·`archives/*` 읽기·쓰기·삭제, 두 접두어의 `s3:ListBucket`), IMDSv2 hop limit 2. 인프라 파일이 바뀌었으므로 병합하면 앱 3개가 모두 재배포된다
- **로컬 실행**: archive의 local 프로필이 `LOCAL_S3_BUCKET`·`LOCAL_S3_REGION`을 요구한다. 팀원의 `archive-local.env`에도 추가해야 앱이 뜬다(값이 비면 기동 실패)
- 처리 기록 테이블 이름을 팀 문서의 `processed_event`가 아니라 `archive_processed_event`로 만들었다(스키마 공유). 이 이름으로 괜찮은지
- `member.purged` 계약(routing key, 본문 `schemaVersion`·`memberId`·`occurredAt`)과 발행 일정. CLAUDE.md에는 archive가 `member.created`를 구독한다고 되어 있는데 보관함은 `memberId`만 저장해 필요 없어 보인다
- FBE-40 병합 시점, member 인증 재구현 시점(그전까지 dev에서 보관함 API는 세션 확인 실패로 401이다)
- 노션상 저장(COLLAGE-08-02) 담당 변경 공유

### CLAUDE.md 변경 제안 (직접 고치지 않음)
- "Dev 배포 필요 설정" 항목에 추가: "archive는 GitHub Variables `DEV_S3_BUCKET`/`DEV_S3_REGION`(비밀값 아님)이 필요하고 workflow `envs`로 넘긴다. 누락 시 env 검증 단계에서 중단된다. S3 자격 증명은 EC2 IAM Role을 쓰며 Access Key를 두지 않는다."
- "현재 상태"에 추가: "`archive-service`는 S3(presigned URL)로 이미지를 저장하는 보관함 API(목록·상세·업로드 주소·저장/교체·삭제)와 탈퇴 회원 파기 서비스(`ArchivePurgeService`, 이벤트 구독은 미구현)를 갖는다. 동시 저장은 `ArchiveRecorder`가 `ON CONFLICT DO NOTHING` INSERT와 행 잠금으로 처리한다."
- "Infrastructure Structure"에 `infrastructure/storage`(외부 파일 저장소 Adapter) 추가
- Test 항목: archive의 `application-test.yaml`은 S3 버킷·리전 더미 값을 직접 가진다(실제 S3에 연결하지 않음)

### iOS
- 앱이 S3에 직접 올리고 썸네일도 앱이 만드는 방식, 업로드 시 발급 때 신고한 `Content-Type`·`Content-Length`를 정확히 보내야 한다는 점(다르면 S3가 403)
- 형식(JPEG·PNG)과 최대 크기(이미지 10MB, 썸네일 1MB)는 가정값이다
- 조회 주소가 만료되어 403이 나면 목록·상세를 다시 요청하는 규칙(응답의 `urlExpiresAt` 사용)
- 저장 응답: 신규 201, 그 밖은 200. 같은 `uploadId`로 재시도하면 같은 결과가 온다

### PM
- 교체 저장 시 `savedAt`을 갱신하도록 구현했다(목록에서 맨 위로 올라온다). 갱신하지 않기로 하면 순서 비교용 컬럼을 새로 추가해야 한다
- 페이지 크기 기본 20(노션 기준, 엔티티 문서는 18)
- 만료된 조회 주소 재요청 규칙(iOS와 함께)

## 6. 남은 작업

- 5단계 B: `member.purged` 구독(계약 합의 후)
- 실제 S3로 한 번 검증: presigned PUT 업로드, CopyObject 후 Content-Type 유지, `ListBucket` 권한이 없을 때 `find`가 404 대신 403을 받는지
- S3 삭제 실패 자동 재시도(지금은 로그만 남고 회원 파기 때 정리된다)
- CLAUDE.md 갱신(위 제안), Jira 번호가 정해지면 브랜치 이름 변경
- 기존 `ArchiveCapacityIntegrationTest`의 테스트 메서드에 `@DisplayName`이 없다(CLAUDE.md 규칙 위반, 이번 변경 전부터). 이번에는 손대지 않았다
- 인프라 Python 테스트를 Windows 또는 CI에서 실행해 확인
- 복사(`copy`) 도중 실패했을 때 파일을 지우지 않는 동작은 "원인을 모르는 오류는 지우지 않는다" 규칙에 따른 것이며, 이 경우를 직접 다루는 단위 테스트는 없다(기록 단계의 미지 오류 테스트만 있다)

## 7. 요구사항 대조 (00~05 문서)

| 문서 | 요구사항 | 상태 |
|---|---|---|
| 00 §3 | API 5개, 응답 형식, 타인 항목 404, 불투명 커서, 오류 코드 001~005, 커서 오류 CM-005, S3 장애 CM-007 | 구현·테스트 |
| 00 §4 | 패키지 구조, application이 S3·Spring Data·AMQP 타입을 모름, `Limit`·`Pageable` 비노출 | 구현. ArchUnit 통과, `application`에 `software.amazon` import 없음 확인 |
| 00 §5 | S3 호출 트랜잭션 밖, 복사 파일 삭제 조건, 같은 `uploadId` 재요청, 이전 발급 시각 무시, 5회 반복 동시 저장, 커밋 후 삭제·실패 로그, 파기 순서 | 구현·테스트 |
| 00 §5 | 회원 파기 이벤트 구독, 큐·DLQ | 하지 않음(5-B) |
| 00 §6 | 환경 설정(local/dev/test yaml, env 예시, Compose, workflow, 배포 스크립트와 테스트) | 구현 |
| 00 §7 | 단위·S3 어댑터·통합·API 테스트 | 작성·통과. 이벤트(RabbitMQ) 테스트는 5-B 범위 |
| 01 | 포트 6개 메서드, 서명 헤더 고정, 404→빈 값, 1,000개 단위, 접두어 검증, `errors()` 확인, 오류 변환, URL 로그 금지, 속성 검증 | 구현·테스트 |
| 02 | 정렬·다음 페이지 조건, 첫/다음 쿼리 분리, size 1~50·기본 20, 마이크로초 커서, `urlExpiresAt`, 빈 목록, `/v3/api-docs` | 구현·테스트 |
| 03 | `UploadId`, `ArchiveImageKeys`, 업로드 주소 발급 규칙, 저장 결과 표 6줄, Recorder 분리, `created_at` 직접 입력, 잠금 재조회, 테마 검증, 동시성 테스트 5종, Controller 테스트, 10회 반복 | 구현·테스트 |
| 04 | DB 삭제 후 S3 삭제, S3 실패해도 200, 재삭제·타인 404, 빈 칸 재사용, 삭제·교체 동시 | 구현·테스트 |
| 05-A | V5 `archive_processed_event`, `markProcessed`, `ArchivePurgeService`(트랜잭션 없음), Recorder `purge`, 테스트 5종 | 구현·테스트 |
