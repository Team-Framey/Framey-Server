package framey.member.domain.exception;

import framey.web.response.ErrorCode;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
@Getter
public enum MemberErrorCode implements ErrorCode {
    UNSAVED_MEMBER_EVENT_NOT_ALLOWED("MEMBER-001","저장되지 않은 회원의 생성 이벤트는 발행할 수 없습니다.");

    private final String value;
    private final String message;
}
