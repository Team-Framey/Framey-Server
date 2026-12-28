package framey.security.domain.exception;

import framey.web.response.ErrorCode;
import framey.web.response.ErrorType;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum AuthErrorCode implements ErrorCode {

    RSA_PUBLIC_KEY_INVALID("AUTH-001", "RSA 공개키 형식이 올바르지 않습니다.", ErrorType.INTERNAL_SERVER_ERROR),
    RSA_PRIVATE_KEY_INVALID("AUTH-002", "RSA 개인키 형식이 올바르지 않습니다.", ErrorType.INTERNAL_SERVER_ERROR),
    RSA_KEY_NOT_CONFIGURED("AUTH-003", "RSA 키가 설정되지 않았습니다.", ErrorType.INTERNAL_SERVER_ERROR),
    MEMBER_REQUIRED("AUTH-004", "회원 로그인이 필요한 기능입니다.", ErrorType.FORBIDDEN),
    SESSION_INACTIVE("AUTH-005", "회원 세션이 만료되었거나 폐기되었습니다.", ErrorType.UNAUTHORIZED),
    VISITOR_SESSION_INVALID("AUTH-006", "비회원 세션이 유효하지 않습니다.", ErrorType.UNAUTHORIZED),
    ACCESS_TOKEN_EXPIRED("AUTH-007", "Access Token이 만료되었습니다.", ErrorType.UNAUTHORIZED),
    INTERNAL_SECRET_NOT_CONFIGURED("AUTH-009", "내부 API 시크릿이 설정되지 않았습니다.", ErrorType.INTERNAL_SERVER_ERROR),
    INTERNAL_API_UNAUTHORIZED("AUTH-010", "내부 API 인증 정보가 올바르지 않습니다.", ErrorType.UNAUTHORIZED),
    SESSION_CHECK_URL_INVALID("AUTH-011", "세션 확인 주소 형식이 올바르지 않습니다.", ErrorType.INTERNAL_SERVER_ERROR),
    SESSION_CHECK_HTTPS_REQUIRED("AUTH-012",
            "세션 확인 주소는 HTTPS여야 합니다. HTTP는 allow-insecure-http와 허용 호스트가 필요합니다.",
            ErrorType.INTERNAL_SERVER_ERROR),
    INSECURE_HTTP_NOT_ALLOWED("AUTH-013",
            "운영 환경에서는 allow-insecure-http를 사용할 수 없습니다.", ErrorType.INTERNAL_SERVER_ERROR);

    private final String value;
    private final String message;
    private final ErrorType type;
}
