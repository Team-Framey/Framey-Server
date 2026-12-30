# 5단계: 탈퇴 회원 파기

목표: 탈퇴 후 30일이 지난 회원의 보관함 항목과 파일을 모두 지운다. 노션 MYPAGE-01-04.

먼저 읽기: `.claude/skills/inter-service-communication/SKILL.md` 4~7절

## A. 파기 처리 (바로 가능)

| 파일 | 내용 |
|---|---|
| `db/migration/archive/V5__create_processed_event.sql` | 시작 전에 V5가 비어 있는지 확인. 여러 서비스가 스키마를 함께 쓰므로 테이블 이름은 `archive_processed_event` |
| `application/port/out/ProcessedEventRepository` | `boolean markProcessed(UUID eventId, String eventType, Instant now)` — `on conflict do nothing` |
| `application/service/ArchivePurgeService` | `purge(PurgeMemberArchivesCommand)`. 트랜잭션 없음 |
| `application/service/ArchiveRecorder` | `purge(...)` 추가. 처리 기록과 회원 항목 전체 삭제를 한 트랜잭션에서 |

순서
1. S3에서 `archives/{memberId}/`, `uploads/{memberId}/` 접두어를 삭제한다. 실패하면 예외를 그대로 던져 DB를 건드리지 않는다.
2. DB에 처리 기록을 남기고 회원 항목을 모두 지운다. 이미 처리한 이벤트면 건너뛴다.

팀 문서의 테이블 이름은 `processed_event`다. 다른 서비스와 겹칠 수 있어 접두어를 붙였으니 보고에 적어 확인받는다.

테스트: 항목과 파일 모두 삭제, 다른 회원은 그대로, 같은 이벤트 두 번 처리, S3 실패 시 DB 유지, 항목이 없는 회원도 정상 처리

커밋: `feat: 탈퇴 회원 보관함 파기 처리 구현`

## B. 이벤트 구독 (합의 후)

**이번 실행에서는 하지 않는다. 아래 계약을 백엔드 팀원과 확정한 뒤 별도로 요청받아 시작한다.** 발행 쪽인 member-service가 계약을 소유한다.

| 항목 | 제안 |
|---|---|
| routing key | `member.purged` |
| 본문 | `schemaVersion`(1), `memberId`, `occurredAt` |
| 큐 · DLQ | `archive.member-purged` · `archive.member-purged.dlq` |
| exchange · DLX | `framey.events` · `framey.events.dlx` |

| 파일 | 내용 |
|---|---|
| `infrastructure/event/constant/ArchiveEventConstants` | 큐·라우팅 키. exchange 이름도 여기 둔다. `framey-messaging`에 의존하지 않는다 |
| `infrastructure/event/dto/MemberPurgedPayload` | 수신 record |
| `infrastructure/event/config/ArchiveRabbitConfiguration` | exchange, 큐, DLX, DLQ, 바인딩, JSON 컨버터(`FAIL_ON_UNKNOWN_PROPERTIES` 끔), 재시도 제외 조건 |
| `infrastructure/event/handler/MemberPurgedEventHandler` | 메시지 ID 확인, Command 변환, Service 위임만 |
| `application.yaml` | skill 7절의 표준 재시도 설정(`max-retries: 2`) |

- 메시지 ID가 없거나 UUID가 아니면 `AmqpRejectAndDontRequeueException`
- 예외를 잡아 로그만 남기지 않는다. 정상 처리로 간주되어 메시지가 사라진다
- 로그에는 `messageId`를 남긴다

테스트(RabbitMQ): 정상 수신, 중복 수신, 메시지 ID 누락과 깨진 본문은 재시도 없이 DLQ, 일시적 실패는 재시도 후 DLQ, 모르는 필드 무시

커밋: `feat: 회원 파기 이벤트 구독 추가`

## 검증

```bash
./gradlew :framey-application:archive-service:check
```
