---
name: inter-service-communication
description: Review HTTP communication, RabbitMQ messaging, service boundaries, and reliability patterns in FRAMEY.
---

# Inter-Service Communication

## 절차

### 1. Purpose
FRAMEY 서비스 간 통신 및 외부 시스템 연동 시 계층 간 의존성을 분리하고, 통신 계약을 일관되게 유지한다.

이 Skill은 다음 작업에 적용한다.
- 서비스 간 HTTP 통신
- 외부 API 연동
- RabbitMQ 이벤트 발행
- RabbitMQ 이벤트 수신
- 이벤트 DTO 생성 및 변경
- 메시지 처리 실패 및 재시도 정책 구현

### 1-1. 통신 수단 선택
| 범위 | 수단 | 비고 |
|---|---|---|
| 같은 서비스 내부 도메인 간 | Spring `ApplicationEvent` (`ApplicationEventPublisher` + `@TransactionalEventListener`) | RabbitMQ·HTTP 금지. 이벤트는 서비스 내부 계약 |
| 서비스 간 비동기 (member ↔ collage ↔ archive) | RabbitMQ (`framey-messaging` Outbox) | 아래 4~7절 규칙 |
| 외부 시스템(소셜 로그인 등)·동기 호출 | HTTP | 아래 3절 규칙 |

- 내부 Spring Event 클래스를 RabbitMQ Payload로 재사용하지 않는다. 다른 서비스가 알아야 하는 사실은 별도 RabbitMQ 이벤트로 발행한다.
- `AFTER_COMMIT` 리스너에서 DB를 쓰려면 새 트랜잭션(`REQUIRES_NEW`)이 필요하다. 같은 트랜잭션 안에서 처리해야 하면 `BEFORE_COMMIT` 또는 `@EventListener`를 쓴다.
- `framey-messaging`의 `OutboxRecordedEvent`는 messaging 내부용이므로 서비스 코드가 구독하지 않는다.
- 서비스 내부에서 같은 서비스의 다른 도메인을 호출하기 위해 HTTP/RabbitMQ를 쓰지 않는다.

### 2. Dependency Rules
- 서비스 간 직접적인 Gradle 모듈 의존을 금지한다.
- 다른 서비스의 Entity, Repository, Service를 직접 참조하지 않는다.
- 통신은 Application Port를 통해 수행한다.
- 통신 기술 구현은 Infrastructure 계층에 배치한다.
- Application 및 Domain 계층에서 HTTP Client 또는 RabbitMQ 구현 클래스를 직접 사용하지 않는다.
- 다른 서비스의 통신 DTO를 직접 import하지 않는다.

### 3. HTTP Communication
#### Structure

아래 구조는 `framey-application/{service}/src/main/java/framey/{domain}/` 하위에 배치한다. 작업 전 `find framey-application/{service}/src/main/java -type d`로 실제 패키지 구조를 확인한다.

```text
framey-application/{service}/src/main/java/framey/{domain}/
├── application/
│   └── port/
│       └── out/
│           └── MemberClientPort.java
└── infrastructure/
    └── client/
        ├── MemberHttpClientAdapter.java
        └── dto/
            ├── MemberClientRequest.java
            └── MemberClientResponse.java
```

#### Rules
- 외부 시스템 및 동기 서비스 간 통신은 HTTP를 사용한다.
- HTTP Client 구현은 `infrastructure/client`에 배치한다.
- HTTP Request/Response DTO는 `infrastructure/client/dto`에 배치한다.
- HTTP 응답 DTO를 Application 또는 Domain 계층에 직접 노출하지 않는다.
- Client Adapter에서 HTTP 응답 DTO를 Application 모델로 변환한다.
- Application Service는 HTTP Client Adapter가 아닌 Port에 의존한다.
- HTTP Client에는 연결 및 응답 Timeout을 설정한다.
- 외부 API 오류는 Application 계층에서 처리 가능한 예외로 변환한다.
- 재시도는 멱등성이 보장되는 요청에 한해 적용한다.
- 외부 API 응답 DTO를 Domain Entity로 직접 사용하지 않는다.

### 4. RabbitMQ Communication
#### Structure

```text
framey-application/{service}/src/main/java/framey/{domain}/
├── application/
│   └── port/
│       └── out/
│           └── CollageEventPublisher.java   # 출력 포트 (인터페이스)
└── infrastructure/
    └── event/
        ├── constant/
        │   └── CollageEventConstants.java   # 라우팅 키
        ├── dto/
        │   └── CollageCreatedPayload.java
        ├── publisher/
        │   └── OutboxCollageEventPublisher.java   # 포트 구현 (Outbox 기록)
        └── handler/
            └── CollageCreatedEventHandler.java
```

필요한 역할만 구현하며, 사용하지 않는 패키지는 미리 생성하지 않는다.

#### Event DTO
- RabbitMQ 이벤트 DTO는 `infrastructure/event/dto`에 배치한다.
- 이벤트 DTO는 Java Record로 작성한다.
- 이벤트 Payload에 JPA Entity를 직접 포함하지 않는다.
- 이벤트 계약의 소유권은 발행 서비스에 있다.
- 발행 서비스는 이벤트 이름, 버전, Payload 스키마를 정의한다.
- 구독 서비스는 해당 계약에 맞는 수신 DTO를 자체적으로 정의한다.
- 이벤트 DTO는 서비스별로 독립적으로 관리하지만 동일한 메시지 계약을 준수한다.
- 이벤트 이름과 버전을 명시한다.
- 이벤트 스키마 변경 시 기존 구독자와의 호환성을 검토한다.

#### Publisher
- 이벤트 발행 구현은 `infrastructure/event/publisher`에 배치한다.
- Application 계층은 이벤트 발행 Port에 의존한다.
- Publisher는 해당 Port를 구현한다. Port는 `application/port/out`의 인터페이스이고, 구현체 이름은 방식을 드러낸다(예: `OutboxMemberEventPublisher`). 실제 예: member의 `MemberEventPublisher` → `OutboxMemberEventPublisher`.
- Port의 호출 규약(트랜잭션 필요 여부, 실패 시 예외)을 Port Javadoc에 적는다. Outbox 기반 Port는 저장과 같은 쓰기 트랜잭션 안에서, 식별자가 부여된 뒤에 호출한다 — 트랜잭션이 없으면 `IllegalTransactionStateException`.
- 호출자 오류(저장 전 호출 등 서버 결함)는 `BusinessException`이 아니라 `IllegalStateException`으로 알린다.
- Routing Key는 `infrastructure/event/constant`의 상수(예: `MemberRoutingKeys`)로 관리하고, Payload record는 생성자(compact constructor)에서 필수값·스키마 버전 불변식을 검증한다.
- Application Service에서 `RabbitTemplate`을 직접 사용하지 않는다.
- 메시지 발행에 필요한 Exchange, Routing Key 등은 Infrastructure 설정에서 관리한다.
- 발행 실패 시 처리 정책을 명확히 한다.

#### Handler
- 이벤트 수신 Handler는 `infrastructure/event/handler`에 배치한다.
- Handler는 메시지 수신 및 DTO 변환을 담당한다.
- 비즈니스 로직은 Application Service에 위임한다.
- Handler에서 Repository를 직접 호출하지 않는다.
- Handler에서 Entity를 직접 생성하거나 수정하지 않는다.
- Handler는 수신한 이벤트 DTO를 Application Command로 변환한다.
- Application Service는 RabbitMQ 메시지 DTO에 직접 의존하지 않는다.

### 5. Event Contract
이벤트 계약은 발행 서비스가 소유한다. 메타데이터는 AMQP **헤더**에, 도메인 데이터는 **본문**에 둔다 (본문 envelope를 쓰지 않는다).

| 위치 | 항목 | 값 |
|---|---|---|
| exchange | — | `framey.events` (topic, durable) |
| routing key | — | `{도메인}.{과거형}` 예: `member.created` |
| 헤더 | `messageId` | eventId (UUID) — 구독 측 멱등 키 |
| 헤더 | `eventType` | routing key와 같은 값 |
| 헤더 | `content_type` | `application/json` |
| 본문 | 이벤트 DTO JSON | `schemaVersion` 필드 포함 |

예시 (`member.created`, 발행: member `MemberCreatedPayload`):

```json
{
  "schemaVersion": 1,
  "memberId": 10,
  "occurredAt": "2026-01-01T00:00:00Z"
}
```

#### Rules
- 이벤트 이름은 명확한 과거형 사실을 표현한다.
- 이벤트 버전은 본문의 `schemaVersion`으로 관리한다.
- 필드 추가는 호환 변경이다 — 구독 측 컨버터가 모르는 필드를 무시하도록 구성한다(`FAIL_ON_UNKNOWN_PROPERTIES` 비활성). 필드 삭제·의미 변경·타입 변경은 비호환 변경이므로 `schemaVersion`을 올리거나 새 routing key를 쓴다.
- 발행 DTO와 구독 DTO는 각 서비스가 따로 정의하므로, 계약을 바꾸면 양쪽 DTO와 테스트를 같은 PR 또는 순서가 보장된 PR로 함께 바꾼다.
- 이벤트 Payload는 필요한 데이터만 포함한다.
- 이벤트 계약 변경 시 구독 서비스와의 호환성을 검토한다.
- 호환되지 않는 변경은 새로운 이벤트 버전 도입을 검토한다.
- 도메인별 이벤트 DTO를 `framey-common` 하위 모듈에 추가하지 않는다.

### 6. Transaction & Event Publishing

- DB 트랜잭션과 RabbitMQ 메시지 발행은 기본적으로 하나의 원자적 트랜잭션이 아니다.
- 트랜잭션 커밋 전에 이벤트를 발행하면 롤백된 데이터를 다른 서비스가 처리하게 되므로, 커밋 후 발행(예: `@TransactionalEventListener(phase = AFTER_COMMIT)`)을 기본으로 한다.
- DB 변경과 이벤트 발행의 일관성이 필요한 경우 Transactional Outbox 패턴을 검토한다.
- 이벤트 발행은 `framey-messaging`의 `OutboxRecorder.record(eventId, routingKey, payload)`를 사용한다 — 반드시 기존 트랜잭션 안에서 호출한다(`MANDATORY`). 서비스는 Application Port(예: `MemberEventPublisher`)를 두고, `infrastructure/event/publisher` Adapter가 `OutboxRecorder`를 호출한다.
- 커밋 후 별도 스레드에서 즉시 발행하고, 실패분은 `OutboxRelay`(스케줄러)가 지수 backoff로 재발행한다. 발행 중에는 DB 락·커넥션을 잡지 않는다(선점 → 발행 → 결과 반영). 발행 결과는 `PublishResult`로 다루며(`MessagePublisher` Port), 실패를 예외로 던지지 않는다. 최대 재시도를 넘긴 이벤트는 FAILED + `[OUTBOX_FAILED]` ERROR 로그. 계층 구조는 아래 "Messaging Module Layout" 참조.
- 발행 서비스 yaml에 `publisher-confirm-type: correlated`, `publisher-returns: true`, `template.mandatory: true`가 반드시 있어야 한다.
- 트랜잭션 커밋 이후 이벤트를 발행하더라도 메시지 전달이 보장되는 것은 아니다.
- 이벤트 발행 실패 시 복구 방법을 검토한다.

### 6-1. Background Tracing

- 새 `@Scheduled`·`@Schedules` 메서드는 `..infrastructure.scheduler..`에 두고, 작업 전체를 `try (var ignored = BackgroundTraceId.open("접두어"))`로 감싼다. 유틸리티는 `framey.messaging.infrastructure.logging`에 있다.
- `open`은 `AutoCloseable` 구현체 `BackgroundTraceId`를 반환한다(`MDC.MDCCloseable` 아님). `close()`는 이전 traceId를 복원하고 이전 값이 없으면 제거한다. 중첩 범위·예외 시에도 복원하며 다른 MDC 키는 유지한다.
- `OutboxRelayScheduler`·`OutboxCleanupScheduler`는 RuntimeException을 이 범위 안에서 잡아 ERROR 로그를 남긴다. 범위 종료 후 Spring이 traceId 없이 중복 기록하지 않도록 재전파하지 않는다. 이 정책을 메시지 구독 Handler에 복사해 예외를 삼키면 ACK되어 유실될 수 있으므로 금지한다.
- 다른 스레드로 작업을 넘기는 executor에는 `MdcTaskDecorator`를 적용한다. 장식 시점의 호출자 MDC 전체를 복사하고 실행 후에는 성공·실패에 관계없이 작업 스레드의 이전 MDC를 복원한다(없으면 clear). `outboxTaskExecutor`는 이미 적용되어 있으며 `@Async`가 아니라 명시적 executor 제출을 사용한다.
- `framey.messaging.outbox.scheduling.enabled`는 미설정 시 true(`matchIfMissing = true`)이고 false면 전용 스케줄러 구성 전체를 등록하지 않는다. 통합 테스트에서는 false로 두고 직접 실행한다.
- RabbitMQ 계약에는 traceId 헤더가 없다. 구독 Handler는 `messageId`를 로그에 남기고 필요하면 새 BackgroundTraceId 범위를 연다. 발행 요청과의 분산 trace 전파를 위해 헤더를 추가하는 일은 계약 변경이므로 팀 합의가 필요하다.
- MDC 복원, 다른 스레드로 전파·정리, 스케줄러 오류 로그의 traceId 유지를 단위 테스트로 검증한다.

### 7. Reliability

#### Idempotency
- RabbitMQ 메시지는 중복 전달될 수 있다고 가정한다.
- 메시지 처리 로직은 멱등성을 고려하여 구현한다.
- 동일 이벤트를 여러 번 수신해도 데이터가 중복 생성되지 않도록 한다.
- 이벤트 ID를 사용하여 중복 처리를 방지한다: Handler는 `@Header(name = AmqpHeaders.MESSAGE_ID, required = false)`로 eventId를 받고, Service는 비즈니스 처리와 **같은 트랜잭션**에서 `processed_event`에 `insert ... on conflict do nothing`으로 기록한 뒤, 이미 있으면 건너뛴다.
- `messageId`가 없거나 UUID가 아니면 `AmqpRejectAndDontRequeueException`으로 즉시 DLQ로 보낸다.

#### Retry & DLQ
- 메시지 처리 실패 시 재시도 횟수와 간격을 정의한다.
- 반복 실패한 메시지는 DLQ로 이동하도록 구성한다.
- 무한 재시도로 메시지가 반복 처리되지 않도록 한다.
- 재시도 대상 오류와 재시도하지 않을 오류를 구분한다.
- 표준 설정 (구독 서비스 `application.yaml`):
  ```yaml
  spring.rabbitmq.listener.simple:
    default-requeue-rejected: false   # 거절된 메시지를 큐로 되돌리지 않고 DLX로 보낸다
    retry:
      enabled: true
      max-retries: 2                  # Spring Boot 4: 최초 1회 제외한 재시도 횟수 (max-attempts 아님 — 쓰면 무시됨)
      initial-interval: 1000ms
      multiplier: 2.0
  ```
- 재시도해도 결과가 같은 실패(`AmqpRejectAndDontRequeueException`, `MessageConversionException`)는 `RabbitListenerRetrySettingsCustomizer`의 exception predicate로 재시도에서 제외한다 (원인 체인까지 검사 — 리스너 예외는 컨테이너가 한 번 감싼다).
- 큐는 `{구독서비스}.{이벤트}`, DLQ는 `{큐}.dlq`, DLX는 `framey.events.dlx`. 큐에 `x-dead-letter-exchange`/`x-dead-letter-routing-key`를 설정한다.
- 구독 측 `JacksonJsonMessageConverter`는 Spring Boot `JsonMapper`로 만든다 (`new JacksonJsonMessageConverter()` 기본 생성자 금지 — 발행 측과 JSON 설정이 달라진다).

#### ACK / NACK
- 메시지 처리 성공 여부에 따라 ACK/NACK 정책을 정의한다.
- 메시지 처리 실패를 단순히 로그만 남기고 정상 처리로 간주하지 않는다.
- ACK/NACK 정책은 Listener Container 설정과 일치해야 한다.

### 7-1. Connection Config
- 접속 정보는 프로필별 `spring.rabbitmq.host/port/username/password`로 설정하고, 계정·비밀번호는 env 변수로 주입한다 (local `LOCAL_RABBITMQ_*`, test `TEST_RABBITMQ_*`, dev `DEV_RABBITMQ_*`). yaml에 값을 하드코딩하지 않는다.
- local/test/dev 포트가 다르다 — local 5672, test 5673(`application-test.yaml`), dev는 `framey-dev` 네트워크 내부 `rabbitmq:5672`. 새 env 키를 추가하면 compose, `application-*.yaml`, CI(`pr-ci.yaml`), `pre-push` hook, `dev-deploy.yaml`(`envs`), `deploy-dev.sh`를 함께 갱신한다.
- RabbitMQ 계정은 볼륨 첫 기동 시에만 생성된다. 인증 오류(`ACCESS_REFUSED`/`Not_Authorized`) 시 env 주입 여부 → `deploy-dev.sh`의 `rabbitmqctl authenticate_user` 검증 결과 → `rabbitmqctl change_password`로 계정 맞춤 순으로 확인한다. 데이터를 지우는 볼륨 재생성은 마지막 수단이다.
- dev 배포는 `DEV_RABBITMQ_USER/PASSWORD`가 브로커에 실제 존재하는지 `rabbitmqctl authenticate_user`로 검증하고, 다르면 앱 배포 전에 실패한다.
- 앱 `/actuator/health`는 RabbitMQ 연결 상태를 포함한다 — 브로커 장애 시 dev 배포 healthcheck가 실패할 수 있다.

### 8. Modification Rules
- 다른 서비스의 이벤트 DTO를 직접 import하지 않는다.
- 이벤트 스키마 변경 시 발행자와 구독자의 호환성을 검토한다.
- 이벤트 계약 변경이 필요한 경우 사용자에게 먼저 알린다.
- 공유 모듈에 도메인별 이벤트 DTO를 추가하지 않는다.
- 새로운 통신 기술 도입이 필요한 경우 사용자 승인을 받는다.
- 기존 메시지 계약을 변경할 때는 영향받는 서비스를 확인한다.

### 9. Validation
HTTP 통신 구현 시:
- 정상 응답을 검증한다.
- Timeout 상황을 검증한다.
- 외부 API 오류 응답을 검증한다.
- DTO 변환 결과를 검증한다.

**RabbitMQ 구현 시:**
- 이벤트 직렬화 및 역직렬화를 검증한다.
- Publisher의 메시지 발행 동작을 검증한다.
- Handler의 Application Service 위임을 검증한다.
- 중복 메시지 처리 시나리오를 검증한다.
- 재시도 및 DLQ 설정이 존재하는 경우 실패 시나리오를 검증한다.

검증 결과는 실제 실행 여부와 함께 보고한다.

## Messaging Module Layout (`framey-common/framey-messaging`)

- `domain/{constant,model}` — `OutboxStatus`(PENDING/PUBLISHED/FAILED), `OutboxEvent`(JPA Entity: `claim(claimToken, leaseUntil)`/`markPublished`/`markFailed`, 지수 backoff 5s→최대 5분, 20회 실패 시 FAILED).
- `application/port/out` — 순수 인터페이스(JPA/Rabbit 타입 없음): `OutboxEventRepository`, `JsonPayloadSerializer`, `MessagePublisher`(반환 `application/port/out/dto/PublishResult`). `application/dto/ClaimedOutboxMessage` — 선점 트랜잭션 밖에서 쓰는 발행용 스냅샷(claimToken 포함). `application/event/OutboxRecordedEvent` — 기록 후 커밋 시점에 발행되는 내부 이벤트.
- `application/service` — `OutboxRecorder`(`record(eventId, routingKey, payload)`, `MANDATORY` 트랜잭션, 내부에서 직렬화 후 저장), `OutboxPublisher`(아래 3단계), `OutboxRelay`(재시도 시각이 된 PENDING을 `batchSize`만큼 재발행), `OutboxCleaner`(보관 기간이 지난 PUBLISHED를 배치 단위로 삭제, FAILED는 보존). 배치 크기·보관 기간·lease 같은 운영 값은 `MessagingProperties`에서 읽어 인자로 넘긴다(Relay 100건, 정리 7일·500건·최대 10배치, lease 30초).
- `infrastructure/{persistence,rabbit,serializer,scheduler,event,logging}` — `persistence`(JPA Repository + Adapter, JPQL/SQL 문자열은 `persistence/query/OutboxEventQueries`), `rabbit/{publisher,factory,constant}`(`RabbitMessagePublisher`, 메시지 생성 `RabbitEventMessageFactory`, exchange·헤더 상수 `RabbitMessagingConstants`), `JacksonJsonPayloadSerializer`, `OutboxRelayScheduler`·`OutboxCleanupScheduler`(`@Scheduled`는 여기에만 둔다), `OutboxAfterCommitListener`(커밋 후 즉시 발행), `logging`(`MdcTaskDecorator`, `BackgroundTraceId`).
- `config/` — `MessagingAutoConfiguration`이 `config/outbox/{Persistence,Transaction,Executor,Scheduling}Configuration`, `config/rabbit/RabbitMessagingConfiguration`을 `@Import`한다. 설정값은 `config/properties/MessagingProperties`(`framey.messaging.*`)로 모은다. 전용 빈(`outboxTransactionTemplate`(REQUIRES_NEW), `outboxTaskExecutor`, `outboxTaskScheduler`)은 `defaultCandidate = false`라 `@Qualifier`로만 주입된다.
- **`framey.messaging.*` 설정**: `rabbit.confirm-timeout`(5s), `executor.{core-pool-size,max-pool-size,queue-capacity,await-termination}`(2/4/100/30s), `outbox.publish-lease`(30s), `outbox.scheduling.enabled`(true), `outbox.relay.{initial-delay,fixed-delay,batch-size}`(10s/5s/100), `outbox.cleanup.{initial-delay,fixed-delay,retention,batch-size,max-batches}`(60s/1h/7d/500/10). 기본값은 코드에 있고 member `application.yaml`에 같은 값을 명시했다. 스케줄러의 delay는 `@Scheduled` placeholder(`framey.messaging.outbox.*`)로 읽으므로 키 이름을 바꾸면 스케줄러 애노테이션도 함께 바꾼다.
- **즉시 발행 스레드풀**: `OutboxExecutorConfiguration`의 전용 `outboxTaskExecutor` 빈(기본 2~4 스레드, 큐 100, `AbortPolicy`, `MdcTaskDecorator`로 요청 traceId 전파)을 `OutboxAfterCommitListener`가 주입받아 사용한다(`@Async`/`@EnableAsync` 미사용, 종료 정리는 Spring 빈 라이프사이클). 풀이 가득 차 `TaskRejectedException`이 나거나 발행 중 오류가 나면 PENDING으로 남아 Relay가 재발행한다.
- **발행 3단계(`OutboxPublisher`)**: ① 선점 — 짧은 트랜잭션에서 `FOR UPDATE SKIP LOCKED`로 잡고 새 `claimToken`을 기록하며 `nextRetryAt`을 lease(30초)만큼 미룬 뒤 커밋 ② 발행 — 트랜잭션 없이 브로커 전송 + confirm 대기(최대 5초) ③ 결과 반영 — 짧은 트랜잭션에서 **같은 `claimToken`인 행만** 잠가 PUBLISHED 또는 실패를 기록(lease가 지나 다른 인스턴스가 다시 선점했으면 반영하지 않음). confirm을 기다리는 동안 DB 락·커넥션을 잡지 않는다. 발행 도중 죽으면 lease 만료 후 Relay가 다시 발행한다(at-least-once). 트랜잭션은 `outboxTransactionTemplate`(`REQUIRES_NEW`), 스레드풀은 `outboxTaskExecutor` 빈을 쓴다 — 둘 다 `@Bean(defaultCandidate = false)`라 서비스의 기본 `TransactionOperations`·`Executor` 주입이나 Boot 기본 `transactionTemplate`/`applicationTaskExecutor` 자동 구성에 영향을 주지 않는다(member 통합 테스트가 검증). 이 빈들을 `defaultCandidate = false` 없이 노출하지 않는다.
- 발행 실패는 예외가 아니라 `PublishResult.failed(error)`로 표현한다. Rabbit 발행은 `publisher-confirm-type: correlated` + `publisher-returns: true` + `template.mandatory: true`(발행 서비스 yaml 필수 — 빠지면 컴파일 에러 없이 모든 발행이 실패) 전제이며, 시도마다 새 UUID를 Correlation ID로 쓴 `CorrelationData`(메시지 ID는 eventId) future를 `copy().orTimeout(...)`해 confirm/return을 판정한다 (`CorrelationData.Confirm`은 `ack()`/`reason()` 사용).
- **예외**: messaging의 오류는 모두 서버 쪽 결함이므로 `BusinessException`을 쓰지 않는다 — 불변식 위반은 `IllegalStateException`, 직렬화 실패는 Jackson 예외를 그대로 전파해 500이 되게 한다.
- **`try-catch`는 꼭 필요한 곳에만 둔다**: `rabbitTemplate.send`(`AmqpException`→`PublishResult`), `OutboxPublisher`의 발행 호출(선점 후 예외가 그대로 나가면 실패 횟수가 쌓이지 않아 lease 만료마다 무한 재시도되므로 모든 예외를 실패로 기록), `OutboxRelay` 루프(한 건의 예기치 못한 예외가 배치 전체를 막지 않게 격리), `OutboxRelayScheduler.relay`·`OutboxCleanupScheduler.cleanUp`(RuntimeException을 BackgroundTraceId 범위 안에서 기록하여 traceId를 유지하고, 범위가 닫힌 후 Spring 스케줄러가 같은 예외를 중복 기록하지 않게 한다). 직렬화에는 두지 않고, 커밋 후 리스너는 `TaskRejectedException`(스레드풀 포화)을 잡아 로그만 남기고(AFTER_COMMIT 예외가 호출자에게 전파되지 않게), 실행 중 오류는 `CompletableFuture.exceptionally`로 로그만 남긴다.
- **FAILED 알림**: 최대 재시도를 넘기면 `[OUTBOX_FAILED]` 접두어로 ERROR 로그를 남긴다 — 운영 경보는 이 로그 기준으로 건다. FAILED는 자동 재시도·삭제하지 않는다.
- **스케줄러 토글**: `framey.messaging.outbox.scheduling.enabled`는 설정이 없어도 기본 true(`@ConditionalOnProperty(matchIfMissing = true)`)다. 명시적으로 `false`면 `@EnableScheduling`, `outboxTaskScheduler`, Relay·정리 스케줄러 빈을 모두 등록하지 않는다 (member `application-test.yaml`에서 사용, 테스트는 `relay(batchSize)`/`cleanUp(...)`을 직접 호출).
- 패키지명 `out`은 루트 `.gitignore`의 `out/`에 걸리지 않도록 `!**/src/**/out/` 예외를 둔다.
