package framey.security.presentation;

import framey.security.domain.exception.AuthErrorCode;
import framey.web.exception.BusinessException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@NullMarked
@RequiredArgsConstructor
public class InternalApiAuthenticationFilter extends OncePerRequestFilter {

    public static final String SECRET_HEADER = "X-Internal-Secret";

    private final RequestMatcher internalPaths;
    private final @Nullable String secret;
    private final AuthFailureHandler failureHandler;

    @Override
    protected boolean shouldNotFilter(final HttpServletRequest request) {
        return !internalPaths.matches(request);
    }

    @Override
    protected void doFilterInternal(
            final HttpServletRequest request,
            final HttpServletResponse response,
            final FilterChain filterChain
    ) throws ServletException, IOException {
        if (!isAuthorized(request)) {
            failureHandler.reject(
                    request,
                    response,
                    new BusinessException(AuthErrorCode.INTERNAL_API_UNAUTHORIZED)
            );
            return;
        }
        filterChain.doFilter(request, response);
    }

    private boolean isAuthorized(final HttpServletRequest request) {
        final var headers = request.getHeaders(SECRET_HEADER);
        if (secret == null || secret.isBlank() || !headers.hasMoreElements()) {
            return false;
        }

        final String provided = headers.nextElement();
        if (headers.hasMoreElements()) {
            return false;
        }
        return MessageDigest.isEqual(
                secret.getBytes(StandardCharsets.UTF_8),
                provided.getBytes(StandardCharsets.UTF_8));
    }
}
