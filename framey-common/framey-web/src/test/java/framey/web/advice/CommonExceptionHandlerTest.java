package framey.web.advice;

import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;
import framey.web.exception.InternalException;
import framey.web.exception.InvalidStateException;
import framey.web.exception.ServiceUnavailableException;
import framey.web.response.ApiResponse;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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

    @Test
    @DisplayName("서비스 불가 예외는 비즈니스 예외와 구분하여 503으로 응답한다")
    void handlesUnavailableService() {
        assertResponse(handler.handleServiceUnavailableException(
                new ServiceUnavailableException(CommonErrorCode.SERVICE_UNAVAILABLE, "internal detail")),
                HttpStatus.SERVICE_UNAVAILABLE, CommonErrorCode.SERVICE_UNAVAILABLE);
    }

    @Test
    @DisplayName("비즈니스 예외는 오류 코드의 메시지를 사용하고 내부 상세를 노출하지 않는다")
    void handlesBusinessError() {
        assertResponse(handler.handleBusinessException(
                new BusinessException(CommonErrorCode.INVALID_REQUEST, "private detail")),
                HttpStatus.BAD_REQUEST, CommonErrorCode.INVALID_REQUEST);
    }

    @Test
    @DisplayName("상태 충돌 예외는 도메인 코드로 409로 응답한다")
    void handlesInvalidState() {
        assertResponse(handler.handleInvalidStateException(
                new InvalidStateException(CommonErrorCode.INVALID_REQUEST)),
                HttpStatus.CONFLICT, CommonErrorCode.INVALID_REQUEST);
    }

    @Test
    @DisplayName("제약 조건 위반은 파라미터 오류로 응답한다")
    void handlesConstraintViolation() {
        assertResponse(handler.handleConstraintViolationException(new ConstraintViolationException(Set.of())),
                HttpStatus.BAD_REQUEST, CommonErrorCode.INVALID_REQUEST_PARAMETER);
    }

    @Test
    @DisplayName("서버 내부 예외는 도메인 코드·원인 노출 없이 500으로 응답한다")
    void hidesInternalException() {
        assertResponse(handler.handleInternalException(
                new InternalException(CommonErrorCode.INVALID_REQUEST, new IllegalStateException("database password"))),
                HttpStatus.INTERNAL_SERVER_ERROR, CommonErrorCode.INTERNAL_SERVER_ERROR);
    }

    @Test
    @DisplayName("예상하지 못한 예외는 내부 메시지 없이 500으로 응답한다")
    void hidesUnexpectedError() {
        assertResponse(handler.handleException(new IllegalStateException("database password")),
                HttpStatus.INTERNAL_SERVER_ERROR, CommonErrorCode.INTERNAL_SERVER_ERROR);
    }

    private void assertResponse(final ResponseEntity<ApiResponse<Void>> response,
                                final HttpStatus status, final CommonErrorCode errorCode) {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getCode()).isEqualTo(errorCode.getValue());
        assertThat(response.getBody().getMessage()).isEqualTo(errorCode.getMessage());
        assertThat(response.getBody().getData()).isNull();
    }
}
