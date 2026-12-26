package framey.security.domain.model;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class VisitorTokenFormat {

    public static final String PREFIX = "visitor_";

    public static boolean matches(final String token) {
        return token != null
                && token.startsWith(PREFIX)
                && token.length() > PREFIX.length();
    }
}
