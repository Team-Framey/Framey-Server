package framey.web.advice;

import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;
import framey.web.response.ErrorCode;
import framey.web.response.ErrorResponse;
import framey.web.response.ErrorType;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class CommonExceptionHandlerTest {

    private final CommonExceptionHandler handler = new CommonExceptionHandler();

    @Test
    @DisplayName("존재하지 않는 리소스는 404와 공통 오류 코드로 응답한다")
    void handlesMissingResource() {
        assertResponse(handler.handleNoResourceFoundException(mock(NoResourceFoundException.class)),
                HttpStatus.NOT_FOUND, CommonErrorCode.NOT_FOUND);
    }

    @Test
    @DisplayName("본문과 메서드 인자 검증 실패는 400으로 응답한다")
    void handlesValidation() {
        assertResponse(handler.handleValidationException(mock(MethodArgumentNotValidException.class)),
                HttpStatus.BAD_REQUEST, CommonErrorCode.INVALID_REQUEST_PARAMETER);
        assertResponse(handler.handleValidationException(mock(HandlerMethodValidationException.class)),
                HttpStatus.BAD_REQUEST, CommonErrorCode.INVALID_REQUEST_PARAMETER);
    }

    @ParameterizedTest
    @EnumSource(value = ErrorType.class, names = "INTERNAL_SERVER_ERROR", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("비즈니스 예외는 오류 종류에 맞는 상태로 응답하고 상세 메시지를 노출하지 않는다")
    void respondsByErrorType(final ErrorType type) {
        final var response = handler.handleBusinessException(
                new BusinessException(new TypedError(type), "private detail"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.valueOf(type.name()));
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getCode()).isEqualTo("TEST-001");
        assertThat(response.getBody().getMessage()).isEqualTo("public message");
    }

    @Test
    @DisplayName("서버 오류 종류의 비즈니스 예외는 도메인 코드 대신 공통 코드로 응답한다")
    void hidesInternalErrorCode() {
        assertResponse(handler.handleBusinessException(
                new BusinessException(new TypedError(ErrorType.INTERNAL_SERVER_ERROR))),
                HttpStatus.INTERNAL_SERVER_ERROR, CommonErrorCode.INTERNAL_SERVER_ERROR);
    }

    @Test
    @DisplayName("제약 조건 위반은 파라미터 오류로 응답한다")
    void handlesConstraintViolation() {
        assertResponse(handler.handleConstraintViolationException(new ConstraintViolationException(Set.of())),
                HttpStatus.BAD_REQUEST, CommonErrorCode.INVALID_REQUEST_PARAMETER);
    }

    @Test
    @DisplayName("예상하지 못한 예외는 내부 메시지 없이 500으로 응답한다")
    void hidesUnexpectedError() {
        assertResponse(handler.handleException(new IllegalStateException("database password")),
                HttpStatus.INTERNAL_SERVER_ERROR, CommonErrorCode.INTERNAL_SERVER_ERROR);
    }

    private void assertResponse(final ResponseEntity<ErrorResponse> response,
                                final HttpStatus status, final CommonErrorCode errorCode) {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getCode()).isEqualTo(errorCode.getValue());
        assertThat(response.getBody().getMessage()).isEqualTo(errorCode.getMessage());
        assertThat(response.getBody().getStatus()).isEqualTo(status.value());
        assertThat(response.getBody().getErrors()).isEmpty();
    }

    private record TypedError(ErrorType type) implements ErrorCode {

        @Override
        public String getValue() {
            return "TEST-001";
        }

        @Override
        public String getMessage() {
            return "public message";
        }

        @Override
        public ErrorType getType() {
            return type;
        }
    }
}
