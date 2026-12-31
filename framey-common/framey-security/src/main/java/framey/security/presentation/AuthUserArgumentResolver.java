package framey.security.presentation;

import framey.security.domain.exception.AuthErrorCode;
import framey.security.domain.model.AuthPrincipal;
import framey.security.domain.model.AuthenticatedMember;
import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.core.MethodParameter;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import java.util.Set;

@NullMarked
public class AuthUserArgumentResolver implements HandlerMethodArgumentResolver {

    private static final Set<Class<?>> SUPPORTED_TYPES =
            Set.of(Long.class, AuthenticatedMember.class, AuthPrincipal.class);

    @Override
    public boolean supportsParameter(final MethodParameter parameter) {
        return parameter.hasParameterAnnotation(AuthUser.class)
                && SUPPORTED_TYPES.contains(parameter.getParameterType());
    }

    @Override
    public Object resolveArgument(
            final MethodParameter parameter,
            final @Nullable ModelAndViewContainer mavContainer,
            final NativeWebRequest webRequest,
            final @Nullable WebDataBinderFactory binderFactory
    ) {
        final AuthPrincipal principal = currentPrincipal();
        final Class<?> type = parameter.getParameterType();

        if (type == AuthPrincipal.class) {
            return principal;
        }
        if (!(principal instanceof AuthenticatedMember member)) {
            throw new BusinessException(AuthErrorCode.MEMBER_REQUIRED);
        }

        return type == Long.class ? member.memberId() : member;
    }

    private AuthPrincipal currentPrincipal() {
        final Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof AuthPrincipal principal)) {
            throw new BusinessException(CommonErrorCode.AUTHENTICATION_REQUIRED);
        }
        return principal;
    }
}
