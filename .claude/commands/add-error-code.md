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
- 한국어 메시지와 오류의 종류(`ErrorType`)를 지정한다 — 예(형식 설명용 이름): `SOCIAL_ACCOUNT_EXISTS("MEMBER-016", "이미 가입한 계정입니다", ErrorType.CONFLICT)`. 종류가 HTTP 상태를 정하며, 던질 때는 `new BusinessException(코드)`만 쓴다
- 서버 내부 결함은 `IllegalStateException`으로 던지고 응답은 `CM-003`으로 가려진다. 메시지용 코드가 필요하면 종류는 `INTERNAL_SERVER_ERROR`로 둔다
- `@Getter` + `@RequiredArgsConstructor` 패턴 사용

### 4. 금지 사항
- `framey-common/framey-web`의 `CommonErrorCode`에 도메인 전용 코드를 추가하지 않는다 — 공통 모듈 수정은 사용자 승인 필요.
- 문자열 하드코딩 예외 메시지를 코드에 직접 쓰지 않는다.
- enum에 `HttpStatus` 필드를 추가하지 않는다. 도메인별 예외 클래스도 만들지 않는다 — 필요한 종류가 `ErrorType`에 없으면 공통 모듈 수정이므로 사용자 승인을 받는다.

### 5. 결과 보고
- 생성/수정한 파일
- 추가한 에러 코드 목록 (코드, 메시지, 종류)
