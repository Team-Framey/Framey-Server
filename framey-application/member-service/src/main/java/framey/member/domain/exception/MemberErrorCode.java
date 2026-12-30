package framey.member.domain.exception;

import framey.web.response.ErrorCode;
import framey.web.response.ErrorType;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
@Getter
public enum MemberErrorCode implements ErrorCode {

    UNSAVED_MEMBER_EVENT_NOT_ALLOWED("MEMBER-001", "저장되지 않은 회원의 생성 이벤트는 발행할 수 없습니다", ErrorType.INTERNAL_SERVER_ERROR),
    INVALID_EVENT_SCHEMA_VERSION("MEMBER-011", "이벤트 스키마 버전은 1 이상이어야 합니다", ErrorType.INTERNAL_SERVER_ERROR),
    INACTIVE_SESSION_ROTATION_NOT_ALLOWED("MEMBER-012", "비활성 세션의 토큰은 교체할 수 없습니다", ErrorType.INTERNAL_SERVER_ERROR),
    INVALID_REISSUE_RETRY_WINDOW("MEMBER-013", "재시도 만료 시각은 토큰 사용 시각 이후여야 합니다", ErrorType.INTERNAL_SERVER_ERROR),
    REISSUE_RESPONSE_REQUIRED("MEMBER-014", "암호화된 재발급 응답은 필수입니다", ErrorType.INTERNAL_SERVER_ERROR),
    INVALID_REFRESH_TOKEN_FORMAT("MEMBER-015", "Refresh Token 형식이 올바르지 않습니다", ErrorType.INTERNAL_SERVER_ERROR),
    INVALID_REISSUE_RESPONSE_FORMAT("MEMBER-016", "재발급 응답 형식이 올바르지 않습니다.", ErrorType.INTERNAL_SERVER_ERROR);

    private final String value;
    private final String message;
    private final ErrorType type;
}
