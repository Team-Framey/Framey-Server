package framey.member.domain.constant;

import framey.member.domain.exception.MemberErrorCode;
import framey.web.exception.BusinessException;

import java.util.Arrays;

public enum SocialProvider {

    GOOGLE,
    KAKAO,
    APPLE;

    public static SocialProvider fromString(final String provider) {
        if (provider == null || provider.isBlank()) {
            throw new BusinessException(MemberErrorCode.SOCIAL_PLATFORM_REQUIRED);
        }

        final String normalized = provider.strip();

        return Arrays.stream(values())
                .filter(value -> value.name().equalsIgnoreCase(normalized))
                .findFirst()
                .orElseThrow(() -> new BusinessException(
                        MemberErrorCode.SOCIAL_PLATFORM_NOT_SUPPORTED
                ));
    }
}
