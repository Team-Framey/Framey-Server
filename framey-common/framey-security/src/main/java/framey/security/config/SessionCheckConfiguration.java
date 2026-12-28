package framey.security.config;

import framey.security.application.port.out.session.MemberSessionValidator;
import framey.security.application.port.out.session.VisitorSessionValidator;
import framey.security.domain.exception.AuthErrorCode;
import framey.security.infrastructure.client.HttpMemberSessionValidator;
import framey.security.infrastructure.client.HttpVisitorSessionValidator;
import framey.security.presentation.InternalApiAuthenticationFilter;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.net.URI;

@Configuration(proxyBeanMethods = false)
class SessionCheckConfiguration {

    @Bean
    @ConditionalOnMissingBean(MemberSessionValidator.class)
    @ConditionalOnProperty(prefix = "framey.auth.session-check", name = "base-url")
    public MemberSessionValidator httpMemberSessionValidator(
            final AuthProperties properties,
            final Environment environment
    ) {
        return new HttpMemberSessionValidator(sessionCheckClient(properties, environment));
    }

    @Bean
    @ConditionalOnMissingBean(VisitorSessionValidator.class)
    @ConditionalOnProperty(prefix = "framey.auth.session-check", name = "base-url")
    public VisitorSessionValidator httpVisitorSessionValidator(
            final AuthProperties properties,
            final Environment environment
    ) {
        return new HttpVisitorSessionValidator(sessionCheckClient(properties, environment));
    }

    private RestClient sessionCheckClient(final AuthProperties properties, final Environment environment) {
        final AuthProperties.SessionCheck sessionCheck = properties.sessionCheck();
        validateScheme(sessionCheck, environment);

        final String internalSecret = properties.internal().secret();
        if (!StringUtils.hasText(internalSecret)) {
            throw new IllegalStateException(AuthErrorCode.INTERNAL_SECRET_NOT_CONFIGURED.getMessage());
        }

        final SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(sessionCheck.connectTimeout());
        requestFactory.setReadTimeout(sessionCheck.readTimeout());

        return RestClient.builder()
                .baseUrl(sessionCheck.baseUrl())
                .defaultHeader(InternalApiAuthenticationFilter.SECRET_HEADER, internalSecret)
                .requestFactory(requestFactory)
                .build();
    }

    // 평문 HTTP는 allow-insecure-http + allowed-insecure-hosts에 명시된 내부 정책 예외로만 허용
    private static void validateScheme(
            final AuthProperties.SessionCheck sessionCheck,
            final Environment environment
    ) {
        final URI uri = parseBaseUrl(sessionCheck.baseUrl());

        if (sessionCheck.allowInsecureHttp() && environment.acceptsProfiles(Profiles.of("prod"))) {
            throw new IllegalStateException(AuthErrorCode.INSECURE_HTTP_NOT_ALLOWED.getMessage());
        }
        if (!isHttps(uri) && !isAllowedHttp(uri, sessionCheck)) {
            throw new IllegalStateException(AuthErrorCode.SESSION_CHECK_HTTPS_REQUIRED.getMessage());
        }
    }

    private static URI parseBaseUrl(final String baseUrl) {
        try {
            return URI.create(baseUrl);
        } catch (final IllegalArgumentException e) {
            throw new IllegalStateException(AuthErrorCode.SESSION_CHECK_URL_INVALID.getMessage(), e);
        }
    }

    private static boolean isHttps(final URI uri) {
        return "https".equalsIgnoreCase(uri.getScheme());
    }

    private static boolean isAllowedHttp(final URI uri, final AuthProperties.SessionCheck sessionCheck) {
        return "http".equalsIgnoreCase(uri.getScheme())
                && sessionCheck.allowInsecureHttp()
                && sessionCheck.allowedInsecureHosts().contains(uri.getHost());
    }
}
