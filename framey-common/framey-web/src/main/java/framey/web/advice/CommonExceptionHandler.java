package framey.web.advice;

import java.util.List;
import java.util.stream.Stream;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;
import framey.web.exception.ErrorHttpStatus;
import framey.web.exception.TooManyRequestsException;
import framey.web.response.ErrorCode;
import framey.web.response.ErrorResponse;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestControllerAdvice
public class CommonExceptionHandler {

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethodNotAllowedException(
            final HttpRequestMethodNotSupportedException e
    ) {
        log.warn("{} 발생!", e.getClass().getSimpleName(), e);
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .headers(e.getHeaders())
                .body(ErrorResponse.of(CommonErrorCode.METHOD_NOT_ALLOWED));
    }

    @ExceptionHandler({HttpMediaTypeNotSupportedException.class, HttpMediaTypeNotAcceptableException.class})
    public ResponseEntity<ErrorResponse> handleMediaTypeException(final HttpMediaTypeException e) {
        log.warn("{} 발생!", e.getClass().getSimpleName(), e);
        return ResponseEntity.status(e.getStatusCode())
                .headers(e.getHeaders())
                .contentType(MediaType.APPLICATION_JSON)
                .body(ErrorResponse.of(CommonErrorCode.INVALID_REQUEST, e.getStatusCode().value()));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResourceFoundException(final NoResourceFoundException e) {
        log.warn("{} 발생!", e.getClass().getSimpleName(), e);
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ErrorResponse.of(CommonErrorCode.NOT_FOUND));
    }

    @ExceptionHandler({
            MethodArgumentNotValidException.class,
            HandlerMethodValidationException.class,
            HttpMessageNotReadableException.class,
            MissingServletRequestParameterException.class,
            MissingRequestHeaderException.class,
            MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<ErrorResponse> handleValidationException(final Exception e) {
        if (e instanceof HandlerMethodValidationException validationException
                && validationException.isForReturnValue()) {
            return handleException(e);
        }
        log.warn("{} 발생!", e.getClass().getSimpleName(), e);
        return ResponseEntity.badRequest()
                .body(ErrorResponse.of(CommonErrorCode.INVALID_REQUEST_PARAMETER, toFieldErrors(e)));
    }

    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<ErrorResponse> handleTooManyRequestsException(final TooManyRequestsException e) {
        log.warn("{} 발생! errorCode={}", e.getClass().getSimpleName(), e.getErrorCode().getValue());
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(e.getRetryAfterSeconds()))
                .body(ErrorResponse.of(e.getErrorCode()));
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusinessException(final BusinessException e) {
        final ErrorCode errorCode = e.getErrorCode();
        final HttpStatus status = ErrorHttpStatus.from(errorCode.getType());

        if (status.is5xxServerError()) {
            log.error("{} 발생! errorCode={}", e.getClass().getSimpleName(), errorCode.getValue(), e);
        } else {
            log.warn("{} 발생! errorCode={}", e.getClass().getSimpleName(), errorCode.getValue(), e);
        }

        return ResponseEntity.status(status)
                .body(ErrorResponse.of(status == HttpStatus.INTERNAL_SERVER_ERROR
                        ? CommonErrorCode.INTERNAL_SERVER_ERROR : errorCode));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraintViolationException(final ConstraintViolationException e) {
        log.warn("{} 발생!", e.getClass().getSimpleName(), e);
        return ResponseEntity.badRequest()
                .body(ErrorResponse.of(CommonErrorCode.INVALID_REQUEST_PARAMETER, toFieldErrors(e)));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleException(final Exception e) {
        log.error("{} 발생!", e.getClass().getSimpleName(), e);

        return ResponseEntity.internalServerError()
                .body(ErrorResponse.of(CommonErrorCode.INTERNAL_SERVER_ERROR));
    }

    private List<ErrorResponse.FieldError> toFieldErrors(final Exception e) {
        if (e instanceof BindException bindException) {
            return bindException.getFieldErrors().stream()
                    .map(this::toFieldError)
                    .toList();
        }
        if (e instanceof HandlerMethodValidationException validationException) {
            return Stream.concat(
                    validationException.getBeanResults().stream()
                            .flatMap(result -> result.getFieldErrors().stream())
                            .map(this::toFieldError),
                    validationException.getValueResults().stream()
                            .flatMap(result -> result.getResolvableErrors().stream()
                                    .map(error -> new ErrorResponse.FieldError(
                                            result.getMethodParameter().getParameterName(),
                                            error.getDefaultMessage())))
            ).toList();
        }
        return List.of();
    }

    private List<ErrorResponse.FieldError> toFieldErrors(final ConstraintViolationException e) {
        return e.getConstraintViolations().stream()
                .map(violation -> {
                    final String path = violation.getPropertyPath().toString();
                    return new ErrorResponse.FieldError(
                            path.substring(path.lastIndexOf('.') + 1), violation.getMessage());
                })
                .toList();
    }

    private ErrorResponse.FieldError toFieldError(final FieldError error) {
        return new ErrorResponse.FieldError(error.getField(), error.isBindingFailure()
                ? CommonErrorCode.INVALID_REQUEST_PARAMETER.getMessage() : error.getDefaultMessage());
    }
}
