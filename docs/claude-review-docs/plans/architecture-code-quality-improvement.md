# Plan: 아키텍처 및 코드 품질 개선 (Outbox·로깅·문서 정비)

- Issue: #14 (`claude-review`, 발견 PR #13 범위 초과 분리, 해결 범위 (a)(b)(e))
- PR: #16
- 참고한 기존 기록: `docs/claude-review-docs/solutions/event/member-event-internal-exception.md` (서버 내부 오류는 `InternalException`, 상태는 예외 타입이 결정)

## 문제

PR #13에 한꺼번에 들어간 변경 중 Transactional Outbox, 로깅·TraceId, 아키텍처 문서가 검증 없이 병합되었다.

- (a) Outbox: 트랜잭션 경계, 즉시 발행, 메시지 계약, 직렬화에 대한 테스트가 부족했다.
- (b) 로깅: `BackgroundTraceId`가 닫힐 때 이전 traceId를 복원하지 않았고, 스케줄러 오류가 traceId 없이 기록될 수 있었다. `TraceIdFilter` 경계값과 `LogActivityAspect` 예외 재전파는 검증이 없었다.
- (e) 문서: ArchUnit 공통 규칙, 예외 응답 정책, 테스트 규칙이 코드와 어긋났고 가이드 문서 위치가 흩어져 있었다.
- 공통 예외 처리에 405·401·415·406과 요청 형식 오류(400) 처리가 없었고, Swagger는 도메인 코드를 모두 400으로 표시했다.

## 선택한 해결 방향

1. (a) Outbox 각 구성요소를 단위 테스트로 고정하고, 실제 PostgreSQL을 쓰는 통합 테스트로 커밋·롤백 경계를 검증한다.
2. (b) `BackgroundTraceId`는 `AutoCloseable`로 바꿔 이전 traceId를 복원한다. Relay·Cleanup 스케줄러는 `BackgroundTraceId` 범위 안에서 예외를 기록한다. `MdcTaskDecorator`, `TraceIdFilter`, `LogActivityAspect` 테스트를 추가한다.
3. 예외 응답 정책을 `CommonExceptionHandler`에 모으고, `@ApiErrorCodeExample`에 `exception` 속성과 `@Repeatable`을 추가해 Swagger 상태를 실제 응답과 맞춘다.
4. ArchUnit에 `@Scheduled` 위치 규칙과 application 계층의 기술 비의존 규칙을 3개 서비스와 messaging에 추가한다.
5. (e) 규칙을 `CLAUDE.md`와 스킬에 반영하고 가이드·Compound 문서를 `docs/` 하위로 이동한다.

## 변경 범위

- `framey-common/framey-web`: `CommonExceptionHandler`, `AuthenticationRequiredException`, `ErrorCodeExampleCustomizer`, `ApiErrorCodeExample(s)`, 관련 테스트
- `framey-common/framey-messaging`: `BackgroundTraceId`, `OutboxRelayScheduler`, `OutboxCleanupScheduler`, Outbox·logging·scheduler 테스트, `MessagingArchitectureTest`
- `framey-monitoring`: `TraceIdFilterTest`, `LogActivityAspectTest`
- 서비스: 3개 서비스의 `TeamArchitectureRulesTest`, member `OutboxTransactionIntegrationTest`
- 문서: `CLAUDE.md`, `.claude/skills/api-design`, `.claude/skills/inter-service-communication`, `docs/`로 이동한 가이드·Compound 기록

## 확인 필요

- 이 변경은 `framey-common/**`이라 dev 배포 시 member·collage·archive 3개 앱이 재배포된다. 공통 모듈 변경 승인이 필요하다.
- 새 ArchUnit 규칙은 서비스 공통 규칙이므로 팀 합의가 필요하다.
- RabbitMQ 헤더에 traceId를 싣는 일은 메시지 계약 변경이라 이번 범위에 넣지 않았다.
- 회원가입 Service가 없어 Outbox 발행 경로를 HTTP 요청으로는 end-to-end 검증하지 못했다.
