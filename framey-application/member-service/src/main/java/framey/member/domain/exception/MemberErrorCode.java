package framey.member.domain.exception;

import framey.web.response.ErrorCode;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
@Getter
public enum MemberErrorCode implements ErrorCode {

    UNSAVED_MEMBER_EVENT_NOT_ALLOWED("MEMBER-001", "저장되지 않은 회원의 생성 이벤트는 발행할 수 없습니다"),
    NICKNAME_REQUIRED("MEMBER-002", "닉네임은 비어 있을 수 없습니다"),

    SOCIAL_PLATFORM_REQUIRED("MEMBER-003", "소셜 플랫폼은 비어 있을 수 없습니다"),
    SOCIAL_PROVIDER_ID_REQUIRED("MEMBER-004", "소셜 사용자 식별자는 비어 있을 수 없습니다"),
    SOCIAL_PLATFORM_NOT_SUPPORTED("MEMBER-005", "지원하지 않는 소셜 플랫폼입니다"),

    MEMBER_ALREADY_WITHDRAWN("MEMBER-006", "이미 탈퇴한 회원입니다"),
    MEMBER_NOT_WITHDRAWN("MEMBER-007", "탈퇴 상태가 아닌 회원은 복구할 수 없습니다");

    private final String value;
    private final String message;
}
