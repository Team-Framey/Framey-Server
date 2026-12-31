package framey.security.config;

import framey.security.domain.constant.JwtClaimNames;
import framey.security.domain.exception.AuthErrorCode;
import framey.security.infrastructure.key.RsaKeys;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

@Configuration(proxyBeanMethods = false)
class JwtDecoderConfiguration {

    @Bean
    @ConditionalOnMissingBean(JwtDecoder.class)
    public JwtDecoder accessTokenDecoder(final AuthProperties properties) {
        final AuthProperties.Jwt jwt = properties.jwt();

        final NimbusJwtDecoder decoder = NimbusJwtDecoder
                .withPublicKey(RsaKeys.publicKey(jwt.publicKey()))
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();
        decoder.setJwtValidator(accessTokenValidator(jwt));

        return decoder;
    }

    private static OAuth2TokenValidator<Jwt> accessTokenValidator(final AuthProperties.Jwt jwt) {
        return new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(jwt.issuer()),
                new JwtClaimValidator<@Nullable List<String>>(
                        "aud",
                        audience -> audience != null && audience.contains(jwt.audience())
                ),
                JwtDecoderConfiguration::validateNotExpired,
                new JwtClaimValidator<@Nullable Object>("exp", Objects::nonNull),
                new JwtClaimValidator<>("sub", JwtDecoderConfiguration::hasText),
                new JwtClaimValidator<>(JwtClaimNames.SESSION_ID, JwtDecoderConfiguration::hasText)
        );
    }

    // 기본 validator 대신 만료를 도메인 에러 코드(ACCESS_TOKEN_EXPIRED)로 변환
    private static OAuth2TokenValidatorResult validateNotExpired(final Jwt token) {
        final Instant expiration = token.getExpiresAt();
        if (expiration != null && !Instant.now().isBefore(expiration)) {
            return OAuth2TokenValidatorResult.failure(
                    new OAuth2Error(AuthErrorCode.ACCESS_TOKEN_EXPIRED.getValue())
            );
        }
        return OAuth2TokenValidatorResult.success();
    }

    private static boolean hasText(final @Nullable Object value) {
        return value instanceof String text && !text.isBlank();
    }
}
