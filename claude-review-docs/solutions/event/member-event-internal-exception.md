---
title: 이벤트 발행 시점의 서버 내부 오류는 InternalException으로 500 응답
category: event
tags: [exception, member, outbox, error-handling]
issue: 12
applied_to:
  - CLAUDE.md
  - .claude/skills/api-design/SKILL.md
---

# 이벤트 발행 시점의 서버 내부 오류는 InternalException으로 500 응답

## 증상

`MemberCreatedPayload.from()`에 저장되지 않은 회원(`memberId == null`)이 들어오면 `BusinessException`이 던져졌고,
`CommonExceptionHandler`가 이를 400으로 응답했다. 서버 코드의 호출 순서 오류인데 클라이언트에는 "요청이 잘못됐다"는 신호가 간다.

## 원인

- 이벤트는 Service의 `save()` 직후에만 발행되므로 `memberId == null`은 클라이언트 입력이 아니라 프로그래밍 오류(불변식 위반)다.
- 공통 모듈에는 "서버 내부 결함"을 나타내는 예외가 없어서 가까운 `BusinessException`을 쓰게 됐다. `BusinessException`은 400으로 고정이다.

## 해결

- `framey-web`에 `InternalException(ErrorCode[, cause])`을 추가했다.
- `CommonExceptionHandler`가 `InternalException`을 ERROR 로그로 남기고 `CM-003` 500으로 응답한다. 도메인 코드와 원인은 응답에 노출하지 않는다.
- `MemberCreatedPayload` 생성자에서 `InternalException(MemberErrorCode.UNSAVED_MEMBER_EVENT_NOT_ALLOWED)`으로 검증한다. 에러 코드는 서버 로그에서 추적된다.
- `framey-messaging`은 `framey-web`에 의존하지 않으므로 `IllegalStateException` 등 표준 예외를 유지한다.

## 재발 방지

- 서버 내부 결함(불변식 위반, 예외 변환 등)은 `BusinessException`이 아니라 `InternalException`을 던진다. 규칙은 `CLAUDE.md` Error Handling과 `.claude/skills/api-design/SKILL.md` Exception에 반영했다.
- 예외별 HTTP 상태는 `CommonExceptionHandler`가 결정한다: `BusinessException` 400, `ServiceUnavailableException` 503, `InternalException` 500.
- 확인 필요: 이 오류를 일으키는 호출 경로(회원가입 Service)가 아직 없어 HTTP 500 응답을 end-to-end로 검증하지 못했다. 핸들러·Payload 단위 테스트로 대신 검증했다.
