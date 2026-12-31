package framey.member.infrastructure.security;

import framey.member.application.port.out.token.AccessTokenIssuer;
import framey.member.config.properties.MemberTokenProperties;
import framey.security.config.AuthProperties;
import framey.security.domain.constant.JwtClaimNames;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Component
public class JwtAccessTokenIssuer implements AccessTokenIssuer {

    private final JwtEncoder jwtEncoder;
    private final String issuer;
    private final List<String> audience;
    private final Duration accessTokenTtl;

    public JwtAccessTokenIssuer(
            final JwtEncoder jwtEncoder,
            final AuthProperties authProperties,
            final MemberTokenProperties tokenProperties
    ) {
        final AuthProperties.Jwt jwt = authProperties.jwt();

        this.jwtEncoder = jwtEncoder;
        this.issuer = jwt.issuer();
        this.audience = List.of(jwt.audience());
        this.accessTokenTtl = tokenProperties.accessTokenTtl();
    }

    @Override
    public String issue(final Long memberId, final UUID sessionId, final Instant now) {
        final JwtClaimsSet claims = JwtClaimsSet.builder()
                .id(UUID.randomUUID().toString())
                .issuer(issuer)
                .audience(audience)
                .subject(memberId.toString())
                .claim(JwtClaimNames.SESSION_ID, sessionId.toString())
                .issuedAt(now)
                .expiresAt(now.plus(accessTokenTtl))
                .build();

        return jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }
}
