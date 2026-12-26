package framey.security.presentation;

import java.io.IOException;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.transaction.TransactionException;
import org.springframework.web.filter.OncePerRequestFilter;

import framey.security.application.port.out.session.MemberSessionValidator;
import framey.security.application.port.out.session.VisitorSessionValidator;
import framey.security.domain.exception.AuthErrorCode;
import framey.security.domain.model.VisitorTokenFormat;
import framey.security.domain.model.AuthPrincipal;
import framey.security.domain.model.AuthenticatedMember;
import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class BearerAuthenticationFilter extends OncePerRequestFilter {

    private static final Pattern BEARER_TOKEN = Pattern.compile("(?i:Bearer) +([a-zA-Z0-9._~+/-]+=*)");

    private final JwtDecoder jwtDecoder;
    private final MemberSessionValidator memberSessionValidator;
    private final RequestMatcher publicPaths;
    private final RequestMatcher visitorPaths;
    private final VisitorSessionValidator visitorSessionValidator;
    private final AuthFailureHandler failureHandler;

    @Override
    protected boolean shouldNotFilter(final HttpServletRequest request) {
        return publicPaths.matches(request);
    }

    @Override
    protected void doFilterInternal(
            final HttpServletRequest request,
            final HttpServletResponse response,
            final FilterChain filterChain
    ) throws ServletException, IOException {
        try {
            final String token = resolveToken(request);
            final AuthPrincipal principal = VisitorTokenFormat.matches(token)
                    ? authenticateVisitor(request, token)
                    : authenticateMember(token);
            setAuthentication(principal);
        } catch (BusinessException e) {
            failureHandler.reject(request, response, e);
            return;
        } catch (DataAccessException | TransactionException e) {
            failureHandler.reject(request, response,
                    new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE));
            return;
        }

        filterChain.doFilter(request, response);
    }

    private AuthPrincipal authenticateMember(final String token) {
        final AuthenticatedMember member = decode(token);
        if (!memberSessionValidator.isActive(member)) {
            throw new BusinessException(AuthErrorCode.SESSION_INACTIVE);
        }
        return member;
    }

    private AuthPrincipal authenticateVisitor(final HttpServletRequest request, final String token) {
        if (!visitorPaths.matches(request)) {
            if (visitorSessionValidator.isActive(token)) {
                throw new BusinessException(AuthErrorCode.MEMBER_REQUIRED);
            }
            throw new BusinessException(AuthErrorCode.VISITOR_SESSION_INVALID);
        }
        return visitorSessionValidator.authenticate(token)
                .orElseThrow(() -> new BusinessException(AuthErrorCode.VISITOR_SESSION_INVALID));
    }

    private String resolveToken(final HttpServletRequest request) {
        final var headers = request.getHeaders(HttpHeaders.AUTHORIZATION);
        if (!headers.hasMoreElements()) {
            throw new BusinessException(CommonErrorCode.AUTHENTICATION_REQUIRED);
        }

        final var matcher = BEARER_TOKEN.matcher(headers.nextElement());
        if (headers.hasMoreElements() || !matcher.matches()) {
            throw new BusinessException(CommonErrorCode.AUTHENTICATION_REQUIRED);
        }
        return matcher.group(1);
    }

    private AuthenticatedMember decode(final String token) {
        try {
            final Jwt jwt = jwtDecoder.decode(token);
            return AuthenticatedMember.of(jwt.getSubject(), jwt.getClaimAsString("sid"));
        } catch (JwtValidationException e) {
            final boolean expired = e.getErrors().stream()
                    .anyMatch(error -> AuthErrorCode.ACCESS_TOKEN_EXPIRED.getValue().equals(error.getErrorCode()));
            if (expired) {
                throw new BusinessException(AuthErrorCode.ACCESS_TOKEN_EXPIRED);
            }
            throw new BusinessException(CommonErrorCode.AUTHENTICATION_REQUIRED);
        } catch (JwtException e) {
            throw new BusinessException(CommonErrorCode.AUTHENTICATION_REQUIRED);
        }
    }

    private void setAuthentication(final AuthPrincipal principal) {
        final SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of()));
        SecurityContextHolder.setContext(context);
    }
}
