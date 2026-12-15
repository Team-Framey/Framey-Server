---
title: 공통 HTTP 예외 응답 정책을 CommonExceptionHandler에 모으고 Swagger 상태를 예외 타입으로 표시
category: api
tags: [exception, swagger, http-status, error-code]
issue: 14
pr: 16
applied_to:
  - CLAUDE.md
  - .claude/skills/api-design/SKILL.md
---

# 공통 HTTP 예외 응답 정책을 CommonExceptionHandler에 모으고 Swagger 상태를 예외 타입으로 표시

## 증상

- 지원하지 않는 메서드(405), 인증 필요(401), 미지원 Content-Type·Accept(415·406), 잘못된 JSON·누락된 파라미터·헤더·타입 불일치에 대한 전용 처리가 없었다.
- Swagger의 `@ApiErrorCodeExample`은 도메인 코드를 모두 400으로 표시해 409·500으로 응답하는 코드와 문서가 달랐다.

## 원인

- `CommonExceptionHandler`가 일부 예외만 처리했고, 예외 타입별 상태 매핑이 Swagger 쪽에는 없었다.

## 해결

- `HttpRequestMethodNotSupportedException` → `405 / CM-002` (`Allow` 헤더 유지).
- `AuthenticationRequiredException`(신규) → `401 / CM-006`.
- `HttpMediaTypeNotSupportedException`·`HttpMediaTypeNotAcceptableException` → 415·406과 `CM-001` JSON, 지원 타입 헤더 유지.
- 잘못된·누락된 JSON, 필수 파라미터·헤더 누락, 타입 변환·입력 검증 실패 → `400 / CM-005`. 반환값 검증 실패(`isForReturnValue()`)는 서버 결함이므로 `500 / CM-003`.
- `@ApiErrorCodeExample`에 `exception` 속성(기본 `BusinessException`)과 `@Repeatable`을 추가했다. `InvalidStateException` 409, `ServiceUnavailableException` 503, `InternalException` 500, `AuthenticationRequiredException` 401로 표시하고, `InternalException`은 실제 응답처럼 `CM-003` 예시로 합친다.
- 검증: `CommonExceptionHandlerHttpTest`(MockMvc standalone), `ErrorCodeExampleCustomizerTest`.

## 재발 방지

- 예외별 HTTP 상태는 `CommonExceptionHandler`가 결정하고 `ErrorCode` enum에는 상태를 두지 않는다. 규칙을 `CLAUDE.md` Error Handling과 `api-design` 스킬에 반영했다.
- 새 상태가 필요하면 전용 예외와 핸들러를 공통 모듈에 추가하고, Swagger는 `exception`을 지정한다. 한 API에서 예외 타입이 다르면 어노테이션을 반복 선언한다.
- 확인 필요: `framey-common/**` 변경이므로 dev 배포 시 3개 앱이 재배포된다. 공통 모듈 변경 승인을 받아야 한다.
