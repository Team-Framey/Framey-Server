package framey.member.domain.model.session.vo;

import framey.member.domain.exception.MemberErrorCode;

import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

public record RefreshToken(UUID sessionId, String secret) {

    // 토큰 형식: {세션 ID}.{32바이트 난수의 Base64 URL 문자열}
    private static final char DELIMITER = '.';
    private static final int SESSION_ID_LENGTH = 36;
    private static final int SECRET_LENGTH = 43;
    private static final int SECRET_START_INDEX = SESSION_ID_LENGTH + 1;
    private static final int TOKEN_LENGTH = SECRET_START_INDEX + SECRET_LENGTH;

    public RefreshToken {
        if (sessionId == null || !isValidSecret(secret)) {
            throw new IllegalArgumentException(MemberErrorCode.INVALID_REFRESH_TOKEN_FORMAT.getMessage());
        }
    }

    public static Optional<RefreshToken> parse(final String value) {
        if (!hasValidFormat(value)) {
            return Optional.empty();
        }

        final String id = value.substring(0, SESSION_ID_LENGTH);
        final String secret = value.substring(SECRET_START_INDEX);

        try {
            final UUID sessionId = UUID.fromString(id);

            if (!sessionId.toString().equalsIgnoreCase(id)) {
                return Optional.empty();
            }

            return Optional.of(new RefreshToken(sessionId, secret));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public String value() {
        return sessionId.toString() + DELIMITER + secret;
    }

    private static boolean hasValidFormat(final String value) {
        return value != null
                && value.length() == TOKEN_LENGTH
                && value.charAt(SESSION_ID_LENGTH) == DELIMITER;
    }

    private static boolean isValidSecret(final String secret) {
        if (secret == null || secret.length() != SECRET_LENGTH) {
            return false;
        }

        try {
            final byte[] decoded = Base64.getUrlDecoder().decode(secret);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(decoded).equals(secret);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
