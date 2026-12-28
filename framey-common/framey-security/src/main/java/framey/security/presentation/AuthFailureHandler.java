package framey.security.presentation;

import java.io.IOException;

import org.springframework.http.HttpHeaders;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.web.servlet.HandlerExceptionResolver;

import framey.security.domain.exception.AuthErrorCode;
import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;
import framey.web.exception.ErrorHttpStatus;
import framey.web.response.ErrorCode;
import framey.web.response.ErrorType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public final class AuthFailureHandler implements AuthenticationEntryPoint {

    private final HandlerExceptionResolver exceptionResolver;

    @Override
    public void commence(
            final HttpServletRequest request,
            final HttpServletResponse response,
            final AuthenticationException exception
    ) throws IOException {
        reject(request, response, new BusinessException(CommonErrorCode.AUTHENTICATION_REQUIRED));
    }

    void reject(
            final HttpServletRequest request,
            final HttpServletResponse response,
            final BusinessException exception
    ) throws IOException {
        SecurityContextHolder.clearContext();

        final ErrorCode errorCode = exception.getErrorCode();
        if (errorCode.getType() == ErrorType.UNAUTHORIZED && errorCode != AuthErrorCode.INTERNAL_API_UNAUTHORIZED) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }

        final var resolved = exceptionResolver.resolveException(request, response, null, exception);
        if (resolved == null && !response.isCommitted()) {
            response.sendError(ErrorHttpStatus.from(errorCode.getType()).value());
        }
    }
}
