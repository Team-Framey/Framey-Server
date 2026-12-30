package framey.member.application.dto.session;

import java.time.Duration;

public record IssuedMemberToken(
        String accessToken,
        String refreshToken,
        Duration accessTokenTtl
) {
}
