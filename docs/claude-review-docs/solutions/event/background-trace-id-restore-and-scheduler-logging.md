---
title: 백그라운드 traceId는 닫을 때 이전 값을 복원하고 스케줄러 오류는 범위 안에서 기록
category: event
tags: [logging, traceid, mdc, scheduler, outbox]
issue: 14
pr: 16
applied_to:
  - CLAUDE.md
  - .claude/skills/inter-service-communication/SKILL.md
---

# 백그라운드 traceId는 닫을 때 이전 값을 복원하고 스케줄러 오류는 범위 안에서 기록

## 증상

- `BackgroundTraceId.open()`이 `MDC.putCloseable`을 반환해, 닫을 때 이전 traceId를 복원하지 않고 키를 지웠다. 이미 traceId가 있는 스레드에서 중첩해 열면 바깥 traceId가 사라진다.
- 스케줄러에서 예외가 나면 `try-with-resources`가 먼저 닫힌 뒤 Spring 스케줄러가 예외를 기록하므로 로그에 traceId가 없다.

## 원인

- 열기 전 MDC 값을 저장하지 않았다.
- 예외를 범위 밖으로 그대로 던지면 로깅 시점에는 이미 traceId가 제거되어 있다.

## 해결

- `BackgroundTraceId`를 `AutoCloseable` 구현체로 바꿔 생성 시 이전 traceId를 저장하고, `close()`에서 있으면 복원, 없으면 제거한다. 다른 MDC 키는 건드리지 않는다.
- `OutboxRelayScheduler.relay`, `OutboxCleanupScheduler.cleanUp`은 범위 안에서 `RuntimeException`을 잡아 ERROR 로그를 남긴다. 범위가 닫힌 뒤 Spring이 같은 예외를 traceId 없이 중복 기록하지 않는다.
- `MdcTaskDecorator`는 장식 시점의 호출자 MDC를 전파하고, 실행 후 작업 스레드의 이전 MDC를 복원한다.
- 검증: `BackgroundTraceIdTest`, `MdcTaskDecoratorTest`, `OutboxSchedulerLoggingTest`, `TraceIdFilterTest`(허용 문자·길이 1/64/65 경계), `LogActivityAspectTest`(예외 재전파).

## 재발 방지

- 새 `@Scheduled`·비동기 작업은 `BackgroundTraceId.open("접두어")` 또는 `MdcTaskDecorator`를 적용한다. 규칙은 `CLAUDE.md` Logging & Tracing과 `inter-service-communication` 스킬에 반영했다.
- 스케줄러의 `try-catch`는 traceId 유지가 목적이다. 메시지 구독 Handler에 같은 방식으로 예외를 삼키면 ACK되어 메시지가 유실될 수 있으므로 복사하지 않는다.
- 확인 필요: RabbitMQ 헤더에 traceId가 없어 발행 요청과 구독 로그는 이어지지 않는다. 헤더 추가는 메시지 계약 변경이라 팀 합의가 필요하다.
