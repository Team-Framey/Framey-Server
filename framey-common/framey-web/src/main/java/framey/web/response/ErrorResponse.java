package framey.web.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import framey.web.exception.ErrorHttpStatus;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder(access = AccessLevel.PRIVATE)
public class ErrorResponse {

    private final int status;
    private final String code;
    private final String message;

    // 필드별 유효성 검증 오류가 있는 경우에만 응답에 포함
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private final List<FieldError> errors;

    // ErrorCode에 매핑된 HTTP 상태 코드로 응답
    public static ErrorResponse of(final ErrorCode errorCode) {
        return of(errorCode, List.of());
    }

    // HTTP 상태 코드를 직접 지정해야 하는 경우 사용
    public static ErrorResponse of(final ErrorCode errorCode, final int status) {
        return of(errorCode, status, List.of());
    }

    // 필드별 유효성 검증 오류를 포함
    public static ErrorResponse of(final ErrorCode errorCode, final List<FieldError> errors) {
        return of(errorCode, ErrorHttpStatus.from(errorCode.getType()).value(), errors);
    }

    private static ErrorResponse of(
            final ErrorCode errorCode,
            final int status,
            final List<FieldError> errors
    ) {
        return ErrorResponse.builder()
                .status(status)
                .code(errorCode.getValue())
                .message(errorCode.getMessage())
                .errors(List.copyOf(errors))
                .build();
    }

    public record FieldError(String field, String reason) {
    }
}
