package framey.member.infrastructure.security;

import framey.member.application.dto.session.IssuedMemberToken;
import framey.member.domain.exception.MemberErrorCode;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.format.DateTimeParseException;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ReissueResponseSerializer {

    private static final String DELIMITER = "\n";
    private static final int FIELD_COUNT = 3;

    // 저장 순서: Access Token, Refresh Token, Access Token 유효 시간
    static String serialize(final IssuedMemberToken token) {
        return String.join(
                DELIMITER,
                token.accessToken(),
                token.refreshToken(),
                token.accessTokenTtl().toString()
        );
    }

    static IssuedMemberToken deserialize(final String response) {
        final String[] fields = response.split(DELIMITER, -1);

        if (fields.length != FIELD_COUNT || fields[0].isBlank() || fields[1].isBlank()) {
            throw new IllegalStateException(MemberErrorCode.INVALID_REISSUE_RESPONSE_FORMAT.getMessage());
        }

        return new IssuedMemberToken(fields[0], fields[1], parseTimeToLive(fields[2]));
    }

    private static Duration parseTimeToLive(final String value) {
        try {
            final Duration timeToLive = Duration.parse(value);

            if (timeToLive.isPositive()) {
                return timeToLive;
            }
        } catch (DateTimeParseException e) {
            throw new IllegalStateException(MemberErrorCode.INVALID_REISSUE_RESPONSE_FORMAT.getMessage(), e);
        }

        throw new IllegalStateException(MemberErrorCode.INVALID_REISSUE_RESPONSE_FORMAT.getMessage());
    }
}
