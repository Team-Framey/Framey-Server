package framey.web.exception;

import framey.web.response.ErrorCode;
import framey.web.response.ErrorType;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum CommonErrorCode implements ErrorCode {

    INVALID_REQUEST("CM-001", "요청 값이 올바르지 않습니다.", ErrorType.BAD_REQUEST),
    METHOD_NOT_ALLOWED("CM-002", "지원하지 않는 HTTP 메서드입니다.", ErrorType.METHOD_NOT_ALLOWED),
    INTERNAL_SERVER_ERROR("CM-003", "서버 내부 오류가 발생했습니다.", ErrorType.INTERNAL_SERVER_ERROR),
    NOT_FOUND("CM-004", "리소스를 찾을 수 없습니다.", ErrorType.NOT_FOUND),
    INVALID_REQUEST_PARAMETER("CM-005", "요청 파라미터가 올바르지 않습니다.", ErrorType.BAD_REQUEST),
    AUTHENTICATION_REQUIRED("CM-006", "인증이 필요합니다.", ErrorType.UNAUTHORIZED),
    SERVICE_UNAVAILABLE("CM-007", "서비스를 사용할 수 없습니다.", ErrorType.SERVICE_UNAVAILABLE),
    TOO_MANY_REQUESTS("CM-008", "요청 횟수가 너무 많습니다. 잠시 후 다시 시도해 주세요.", ErrorType.TOO_MANY_REQUESTS);

    private final String value;
    private final String message;
    private final ErrorType type;
}
