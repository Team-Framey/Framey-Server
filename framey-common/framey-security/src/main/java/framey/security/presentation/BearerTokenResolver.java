package framey.security.presentation;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

public final class BearerTokenResolver {

    private static final Pattern BEARER_TOKEN = Pattern.compile("(?i:Bearer) +([a-zA-Z0-9._~+/-]+=*)");

    private BearerTokenResolver() {
    }

    public static Optional<String> resolve(final List<String> headers) {
        if (headers.size() != 1) {
            return Optional.empty();
        }

        final var matcher = BEARER_TOKEN.matcher(headers.getFirst());

        return matcher.matches()
                ? Optional.of(matcher.group(1))
                : Optional.empty();
    }
}
