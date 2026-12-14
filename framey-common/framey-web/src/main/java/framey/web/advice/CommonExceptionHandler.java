package framey.web.advice;

import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;
import framey.web.exception.InternalException;
import framey.web.exception.InvalidStateException;
import framey.web.exception.ServiceUnavailableException;
import framey.web.response.ApiResponse;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import static framey.web.response.ApiResponse.fail;

@Slf4j
@RestControllerAdvice
public class CommonExceptionHandler {

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNoResourceFoundException(final NoResourceFoundException e) {
        log.warn("{} 발생!", e.getClass().getSimpleName(), e);
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(fail(CommonErrorCode.NOT_FOUND));
    }

    @ExceptionHandler({
            MethodArgumentNotValidException.class,
            HandlerMethodValidationException.class
    })
    public ResponseEntity<ApiResponse<Void>> handleValidationException(final Exception e) {
        log.warn("{} 발생!", e.getClass().getSimpleName(), e);
        return ResponseEntity.badRequest()
                .body(fail(CommonErrorCode.INVALID_REQUEST_PARAMETER));
    }

    @ExceptionHandler(ServiceUnavailableException.class)
    public ResponseEntity<ApiResponse<Void>> handleServiceUnavailableException(final ServiceUnavailableException e) {
        log.warn("{} 발생! errorCode = {}", e.getClass().getSimpleName(), e.getErrorCode().getValue(), e);

        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(fail(e.getErrorCode()));
    }

    @ExceptionHandler(InvalidStateException.class)
    public ResponseEntity<ApiResponse<Void>> handleInvalidStateException(final InvalidStateException e) {
        log.warn("{} 발생! errorCode={}", e.getClass().getSimpleName(), e.getErrorCode().getValue(), e);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(fail(e.getErrorCode()));
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusinessException(final BusinessException e) {
        log.warn("{} 발생! errorCode={}", e.getClass().getSimpleName(), e.getErrorCode().getValue(), e);
        return ResponseEntity.badRequest()
                .body(fail(e.getErrorCode()));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleConstraintViolationException(final ConstraintViolationException e) {
        log.warn("{} 발생!", e.getClass().getSimpleName(), e);
        return ResponseEntity.badRequest()
                .body(fail(CommonErrorCode.INVALID_REQUEST_PARAMETER));
    }

    @ExceptionHandler(InternalException.class)
    public ResponseEntity<ApiResponse<Void>> handleInternalException(final InternalException e) {
        log.error("{} 발생! errorCode={}", e.getClass().getSimpleName(), e.getErrorCode().getValue(), e);

        return ResponseEntity.internalServerError()
                .body(fail(CommonErrorCode.INTERNAL_SERVER_ERROR));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleException(final Exception e) {
        log.error("{} 발생!", e.getClass().getSimpleName(), e);

        return ResponseEntity.internalServerError()
                .body(fail(CommonErrorCode.INTERNAL_SERVER_ERROR));
    }
}
