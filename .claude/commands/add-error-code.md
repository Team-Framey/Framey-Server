---
description: Add a domain-specific ErrorCode to the target FRAMEY service following project conventions.
argument-hint: "<service> <error-description>"
allowed-tools: Read, Grep, Glob, Edit, Write
---

# Add ErrorCode

$ARGUMENTS에 지정된 도메인의 ErrorCode를 추가한다.

## 절차

### 1. 대상 확인
- 대상 서비스(member/collage/archive)를 확인한다.
- 추가할 오류 상황을 파악한다.
- 불명확하면 사용자에게 질문한다.

### 2. 기존 코드 분석
- 탐색 전 대상 서비스의 실제 패키지 구조를 확인한다: `find framey-application/{service}/src/main/java -type d`.
- 대상 서비스의 기존 `{Domain}ErrorCode` enum이 있는지 확인한다 — 있으면 항목만 추가한다.
- 형식 참조: `framey-common/framey-web/src/main/java/framey/web/exception/CommonErrorCode.java`
- 동일한 의미의 기존 코드가 있는지 확인해 중복 생성을 방지한다.

### 3. ErrorCode 생성 또는 추가
- 위치: `framey-application/{service}/src/main/java/framey/{domain}/domain/exception/` (예: member → `.../framey/member/domain/exception/MemberErrorCode.java`) — 기존 패키지 구조와 다르면 실제 구조를 따른다.
- `framey.web.response.ErrorCode` 인터페이스 구현
- 코드 형식: `{서비스 Prefix}-###` (예: `MEMBER-001`, `COLLAGE-001`, `ARCHIVE-001`) — 001부터 순차 부여
- 한국어 메시지 지정 (HTTP 상태는 enum에 쓰지 않는다 — `CommonExceptionHandler`가 결정: `BusinessException` 400, `ServiceUnavailableException` 503, `InternalException` 500 — 서버 내부 결함용 코드는 `InternalException`과 함께 쓰며 응답에는 `CM-003`으로 가려진다)
- `@Getter` + `@RequiredArgsConstructor` 패턴 사용

### 4. 금지 사항
- `framey-common/framey-web`의 `CommonErrorCode`에 도메인 전용 코드를 추가하지 않는다 — 공통 모듈 수정은 사용자 승인 필요.
- 문자열 하드코딩 예외 메시지를 코드에 직접 쓰지 않는다.
- enum에 `HttpStatus` 필드를 추가하지 않는다 — 다른 상태가 필요하면 전용 예외 + 핸들러를 공통 모듈에 추가해야 하므로 사용자 승인을 받는다.

### 5. 결과 보고
- 생성/수정한 파일
- 추가한 에러 코드 목록 (코드, 메시지)
