# 설계: 콜라주 보관함(archive-service)

- 범위: `framey-application/archive-service` 전체 (노션 COLLAGE-08-02, ARCHIVE-01-01 ~ 04, MYPAGE-01-04의 보관함 파기)
- 기준 브랜치: `feat/FBE-40-domain-model-and-security` (dev 미병합)
- Jira: 미정. 번호가 정해지면 브랜치 이름의 `NO-ISSUE`를 바꾼다
- 참고: `docs/guide-docs/common-docs/엔티티관련문서.md`, `예외처리관련문서.md`, `Swagger적용관련문서.md`, `.claude/skills/{api-design,domain-design,persistence,inter-service-communication}`
- 기존 Solution 중 참고: `solutions/architecture/archunit-scheduler-location-and-application-tech-rules.md` (application 계층은 Spring Data·AMQP 타입을 쓰지 않는다)

## 1. 결정된 것과 가정

| 구분 | 내용 |
|---|---|
| 결정 | 이미지 저장소는 S3를 쓴다 (팀원과 합의) |
| 결정 | 회원당 100개, `(memberId, workId)`가 같으면 교체, 가장 작은 빈 칸 사용, 이전 시각의 결과로 덮어쓰지 않음 |
| 가정 | 앱이 S3에 직접 올린다(presigned URL). 최종 이미지와 썸네일 모두 앱이 만든다 → iOS 합의 필요 |
| 가정 | 페이지 크기는 노션 기준 20개 (엔티티 문서는 18개) |
| 가정 | 교체 저장 시 `savedAt`을 갱신한다 → PM 결정 필요 |

서버를 거쳐 업로드하지 않는 이유: Nginx 기본 본문 제한이 1MB이고, dev 앱 컨테이너 메모리가 768MB라 이미지를 중계할 이유가 없다.

## 2. 저장 흐름

1. 앱이 `workId`로 업로드 주소를 요청한다. 새 작업인데 이미 100개면 이때 409로 알려 불필요한 업로드를 막는다.
2. 서버가 이미지·썸네일용 presigned PUT 주소(10분)를 발급한다.
3. 앱이 S3의 임시 경로에 두 파일을 올린다.
4. 앱이 저장을 요청하면 서버가 파일의 존재·크기·형식을 확인하고 최종 경로로 복사한 뒤 DB에 기록한다.
5. 커밋 후 교체된 옛 파일을 지운다.

### S3 키

| 용도 | 키 | 정리 |
|---|---|---|
| 임시 | `uploads/{memberId}/{workId}/{uploadId}/{image,thumbnail}` | 수명 주기 규칙으로 1일 후 자동 삭제 |
| 최종 | `archives/{memberId}/{workId}/{uploadId}/{image,thumbnail}` | 교체·삭제·파기 시 서버가 삭제 |

- `uploadId`는 `{발급시각 epochMilli}-{UUID}`다. 임시와 최종을 나누면 업로드만 하고 저장하지 않은 파일이 남지 않고, 아직 유효한 업로드 주소로 저장된 이미지를 바꿀 수도 없다.
- 버킷은 비공개로 두고 조회도 presigned GET 주소로만 한다. 회원 ID를 앞에 두어 파기할 때 접두어로 한 번에 찾는다.

## 3. API

모든 응답은 `ResponseEntity<ApiResponse<T>>`, 회원은 `@AuthUser final Long memberId`로 받는다. 비회원 토큰은 공통 모듈이 `403 / AUTH-004`로 거절한다.

| 기능 | Method · 경로 | 요청 | 응답 |
|---|---|---|---|
| 업로드 주소 발급 | `POST /api/v1/archives/upload-urls` | `workId`, 파일별 `contentType`·`contentLength` | `uploadId`, 주소 2개, `expiresAt` |
| 저장·교체 | `PUT /api/v1/archives/works/{workId}` | `uploadId`, `themeId`, `themeName` | 신규 201, 교체 200. `archiveId`, `savedAt` |
| 목록 | `GET /api/v1/archives?cursor=&size=20` | 불투명 커서 | `items[]`(archiveId, themeName, savedAt, thumbnailUrl), `nextCursor`, `hasNext`, `urlExpiresAt` |
| 상세 | `GET /api/v1/archives/{archiveId}` | - | archiveId, themeName, savedAt, imageUrl, `urlExpiresAt` |
| 삭제 | `DELETE /api/v1/archives/{archiveId}` | - | 200 |

- 재공유(ARCHIVE-02)와 재다운로드(ARCHIVE-03)는 상세의 `imageUrl`을 쓰므로 API를 따로 만들지 않는다.
- 다른 회원의 항목은 존재를 드러내지 않도록 404로 응답한다.
- 커서는 `(savedAt, archiveId)`를 Base64로 감싼 값이다. `size + 1`개를 조회해 다음 페이지 여부를 정한다. `idx_archive_member_cursor`를 그대로 쓴다.

### 오류 코드 (`ArchiveErrorCode`)

| 코드 | 이름 | 종류 |
|---|---|---|
| ARCHIVE-001 | `ARCHIVE_NOT_FOUND` | NOT_FOUND |
| ARCHIVE-002 | `ARCHIVE_FULL` | CONFLICT |
| ARCHIVE-003 | `UPLOADED_IMAGE_NOT_FOUND` | BAD_REQUEST |
| ARCHIVE-004 | `INVALID_IMAGE` | BAD_REQUEST |
| ARCHIVE-005 | `ARCHIVE_SAVE_CONFLICT` | CONFLICT |

잘못된 커서는 `CM-005`, S3 장애는 `CM-007`(503)을 재사용한다.

## 4. 패키지 구조

```text
framey/archive/
├── presentation/            ArchiveController, ArchiveApiDocs, dto/{request,response}
├── application/
│   ├── service/             ArchiveQueryService, ArchiveUploadService, ArchiveSaveService,
│   │                        ArchiveDeleteService, ArchivePurgeService
│   ├── dto/                 Command, Result, ArchiveCursor
│   └── port/out/            CollageArchiveRepository, ArchiveImageStorage, ProcessedEventRepository
├── domain/                  model/CollageArchive(기존), exception/ArchiveErrorCode
└── infrastructure/
    ├── persistence/         CollageArchiveJpaRepository, JpaCollageArchiveRepository, query/
    ├── storage/             S3ArchiveImageStorage, S3Configuration, S3StorageProperties
    └── event/               handler, dto, constant, config
```

- `application`은 S3·Spring Data·AMQP 타입을 모른다. `Limit`, `Pageable`도 Port에 노출하지 않고 `int`로 받는다.
- AWS SDK는 archive 모듈의 `build.gradle`에만 추가하고 연결·응답 제한 시간을 설정한다. 공유 모듈은 바꾸지 않는다.

## 5. 구현에서 주의할 점

### 저장 트랜잭션
- S3 호출(확인·복사)은 트랜잭션 밖에서, DB 기록만 짧은 트랜잭션에서 한다.
- 복사한 파일은 `ARCHIVE_FULL`이거나 이전 시각의 요청이라 반영하지 않은 때만 지운다. 원인을 모르는 오류에서는 지우지 않는다. 같은 `uploadId`의 다른 요청이 이미 저장에 성공했을 수 있다.
- 같은 `uploadId`로 다시 요청하면 이미 저장된 결과를 그대로 반환한다(앱 재시도 대비).
- 발급 시각이 저장된 `savedAt`보다 이전인 요청은 반영하지 않고 현재 저장된 결과를 반환한다. `savedAt`에는 `uploadId`의 발급 시각을 넣는다.

### 동시 저장
예외를 잡아 재시도하지 않고, 충돌하면 0건을 돌려주는 INSERT로 처리한다. PostgreSQL은 제약 위반 예외가 나면 그 트랜잭션을 더 쓸 수 없기 때문이다.

한 트랜잭션 안에서 최대 5번 반복한다. 충돌할 때마다 적어도 한 요청은 성공하므로, 같은 회원이 동시에 5개를 저장해도 모두 끝난다.
1. `(memberId, workId)` 행을 `FOR UPDATE`로 조회한다. 있으면 순서를 비교한 뒤 `resave(...)`로 교체하고 끝낸다.
2. 없으면 가장 작은 빈 칸을 찾는다. 없으면 `ARCHIVE_FULL`이다.
3. `INSERT ... ON CONFLICT DO NOTHING`으로 저장한다. 1건이면 끝낸다.
4. 0건이면 같은 작업이 먼저 저장됐거나 같은 칸을 다른 요청이 잡은 것이므로 1번부터 다시 한다. 1번에서 두 경우가 자연히 갈린다.

5번 모두 실패하면 `ARCHIVE_SAVE_CONFLICT`를 던진다. 교체와 삭제는 행 잠금으로 순서가 정해지므로 `@Version`은 최종 방어선으로만 남는다.

### 파일 삭제
- 커밋 후 삭제한다. 실패해도 요청은 성공으로 두고 `[ARCHIVE_IMAGE_DELETE_FAILED]` ERROR 로그로 남긴다. 남은 파일은 회원 파기 때 접두어 삭제로 정리된다.
- 직접 삭제한 이미지가 오래 남을 수 있다는 한계가 있어, 자동 재시도는 후속 작업으로 둔다.

### 회원 파기
- 발행 계약의 소유자는 member-service다. `member.purged`(`schemaVersion`, `memberId`, `occurredAt`)를 제안하고 합의 후 구현한다.
- 큐 `archive.member-purged`, DLX `framey.events.dlx`, DLQ `archive.member-purged.dlq`. `max-retries: 2`, 메시지 ID가 없거나 변환할 수 없으면 바로 DLQ로 보낸다.
- S3 삭제 → DB 삭제와 처리 기록(`archive_processed_event`)(같은 트랜잭션) 순서다. S3 삭제가 실패하면 예외를 던져 재시도하며, 여러 번 실행해도 결과가 같다.
- `framey-messaging`에 의존하면 archive에도 `outbox_event` 테이블이 필요해진다. 구독만 하므로 의존하지 않고 구독 설정을 archive 안에 둔다.
- 보관함은 `memberId` 값만 저장하므로 `member.created` 구독은 필요 없어 보인다. CLAUDE.md에는 archive가 구독한다고 되어 있어 확인이 필요하다.

## 6. 환경 준비

작업 순서는 `README.md`를 따른다.

### 1단계에서 함께 바꿀 설정
`S3_BUCKET`, `S3_REGION`을 `LOCAL_`/`DEV_` 접두어로 추가한다. 비밀값이 아니므로 GitHub Variable로 둔다.
- archive의 `application-local.yaml`, `application-dev.yaml`. `application-test.yaml`에는 더미 값을 직접 적어 공유 `build.gradle`을 바꾸지 않는다.
- `framey-env/{local,dev}.env.example`
- dev Compose의 `archive-dev`, dev 배포 workflow의 `env`·`envs`, 배포 스크립트의 필수 변수 검증과 그 테스트
- 인프라 파일이 바뀌므로 병합하면 앱 3개가 모두 재배포된다.

### AWS에서 준비할 것 (계정 관리자)
- 비공개 버킷, `uploads/` 1일 만료 규칙
- dev EC2의 IAM Role에 `uploads/*`, `archives/*` 읽기·쓰기·삭제와 접두어 목록 조회 권한(`s3:ListBucket`은 두 접두어 모두). 목록 권한이 없으면 없는 파일을 확인할 때 404가 아니라 403이 온다. Access Key는 발급하지 않는다.
- 컨테이너에서 Role을 읽을 수 있는지 확인 (IMDSv2 hop limit 2)
- Role 자격 증명으로 만든 주소는 자격 증명이 만료되면 함께 만료되므로 조회 주소는 1시간으로 둔다.

## 7. 테스트

모든 테스트에 한국어 `@DisplayName`을 붙인다.
- 단위: 커서 변환, 가장 작은 빈 칸 선택, 100개일 때 신규 거절·교체 허용, 이전 요청 무시, 재시도 분기, S3 실패 처리
- S3 어댑터: 서명 결과의 경로·만료·헤더 검증(네트워크 없이 가능), 호출 오류의 503 변환
- 통합(PostgreSQL): 커서 정렬과 페이지 경계, 마지막 한 칸에 동시 저장, 같은 작업 동시 저장
- API(MockMvc): 401, 비회원 403, 타인 항목 404. member 인증이 아직 없으므로 `MemberSessionValidator`를 mock으로 둔다
- 이벤트(RabbitMQ): 중복 수신, DLQ 이동

각 단계를 끝내기 전에 `./gradlew :framey-application:archive-service:check`를 통과시킨다. 통합 테스트에는 Docker가 필요하다.

## 8. 확인 필요

| 항목 | 상대 | 필요한 시점 |
|---|---|---|
| 앱이 S3에 직접 업로드하고 썸네일도 만드는 방식, 이미지 형식과 최대 크기 | iOS | 3단계 배포 전 |
| 조회 주소가 만료되어 403이 나면 목록·상세를 다시 요청하는 규칙 (명세는 403·404에 재요청하지 않음) | iOS, PM | 2단계 배포 전 |
| 버킷과 IAM Role 준비, 배포 설정 변경 승인 | 백엔드 | 1단계 배포 전 |
| FBE-40 병합 시점, member 인증 재구현 시점 | 백엔드 | 가능한 빨리 |
| 노션상 저장(COLLAGE-08-02) 담당이 다른 팀원으로 되어 있어 담당 변경 공유 | 백엔드 | 3단계 배포 전 |
| 교체 시 `savedAt` 갱신 여부. 갱신하지 않으면 순서 비교용 컬럼을 새로 추가해야 한다 | PM | 3단계 배포 전 |
| `member.purged` 계약과 발행 일정, `member.created` 구독 필요 여부 | 백엔드 | 5단계 시작 전 |

## 9. 이번 범위에서 제외

- 보관함에서 다시 편집하기, 프레임 정보 저장 (선호도는 앱이 Amplitude로 측정)
- S3 삭제 실패 자동 재시도, CDN 연결
