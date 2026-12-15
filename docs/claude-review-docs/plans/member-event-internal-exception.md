# Plan: 이벤트 발행 시점의 서버 내부 오류를 500으로 응답

- Issue: #12 (`claude-review`, 발견 PR #11, 심각도 major)
- 참고한 기존 기록: 없음 (`docs/claude-review-docs/solutions/event/`에 기록이 아직 없다)

## 문제

`MemberCreatedPayload.from()`이 저장되지 않은 회원(`memberId == null`)을 만나면 `BusinessException`을 던졌다.
이 조건은 클라이언트 입력이 아니라 "Service가 `save()` 후에 호출해야 한다"는 프로그래밍 불변식 위반인데,
`BusinessException`은 `CommonExceptionHandler`에서 400으로 응답되어 클라이언트에 "요청이 잘못됐다"는 잘못된 신호를 준다.
`CLAUDE.md`의 Error Handling 규칙("서버 내부 오류에는 `BusinessException`을 쓰지 않는다")과도 어긋난다.

## 선택한 해결 방향

Issue의 옵션 2(전용 예외 타입)를 따르되, 에러 코드 추적을 유지하기 위해 `ErrorCode`를 받는 `InternalException`을 `framey-web`에 추가한다.

1. `InternalException(ErrorCode[, cause])`를 `framey-common/framey-web`에 추가한다 (공통 모듈 변경).
2. `CommonExceptionHandler`가 `InternalException`을 ERROR 로그로 남기고, 도메인 코드·원인 없이 `CM-003` 500으로 응답한다.
3. `MemberCreatedPayload`의 검증을 생성자(compact constructor)로 옮기고 `InternalException(MemberErrorCode.UNSAVED_MEMBER_EVENT_NOT_ALLOWED)`을 던진다.
4. `framey-messaging`은 `framey-web`에 의존하지 않으므로 기존대로 표준 예외(`IllegalStateException`)를 유지한다.
5. 사용 기준을 `CLAUDE.md`와 `api-design` 스킬에 반영한다.

## 변경 범위

- `framey-common/framey-web`: `InternalException`, `CommonExceptionHandler`, 핸들러 테스트
- `member-service`: `MemberCreatedPayload`, 관련 테스트
- 문서: `CLAUDE.md` Error Handling, `.claude/skills/api-design/SKILL.md`, `.claude/commands/add-error-code.md`

## 확인 필요

- 아직 이 오류를 일으키는 호출 경로(회원가입 Service)가 없어 HTTP 500 응답을 end-to-end로 검증하지는 못했다. 핸들러 단위 테스트와 Payload 단위 테스트로 대신 검증했다.
- Issue의 "다른 서비스 이벤트 DTO도 동일 패턴 적용"은 아직 다른 서비스에 이벤트 DTO가 없어 해당 없음이다. 규칙은 문서에 남겼다.
