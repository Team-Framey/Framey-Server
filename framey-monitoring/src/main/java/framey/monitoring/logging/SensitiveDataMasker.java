package framey.monitoring.logging;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.regex.Pattern;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class SensitiveDataMasker {

    private static final String MASK = "***";
    private static final String MASK_WITH_PREFIX = "$1" + MASK;

    private static final String PEM_PRIVATE_KEY =
            "(?s)-----BEGIN [A-Z ]*PRIVATE KEY-----.*?(?:-----END [A-Z ]*PRIVATE KEY-----|\\z)";
    private static final String BASE64_KEY = "\\bMII[\\w+/=]{100,}+";
    private static final String JWT =
            "(?<![\\w-])(?=[\\w-]++\\.[\\w-]++\\.)([\\w-]*?)\\beyJ[\\w-]++\\.[\\w-]++\\.[\\w-]*+";
    private static final String AUTHORIZATION = "(?i)\\b(Bearer|Basic)\\s++[\\w.~+/=-]++";
    private static final String COOKIE_HEADER = "(?i)(\\b(?:set-cookie|cookie)[ \\t]*:[ \\t]*)[^\\r\\n]*+";
    private static final String VISITOR_SESSION = "(?<![\\w-])visitor_[A-Za-z0-9_-]{43}(?![\\w-])";
    private static final String MEMBER_SESSION =
            "(?i)(?<![\\w-])[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}\\.[A-Za-z0-9_-]{43}(?![\\w-])";
    private static final String RANDOM_VALUE =
            "(?<![\\w-])(?=[\\w-]*[a-z])(?=[\\w-]*[A-Z])(?=[\\w-]*\\d)[\\w-]{43}(?![\\w-])";
    private static final String URI_USER_INFO = "(://[^\\s/:@]*+:)[^\\s/@]++@";
    private static final String EMAIL = "(?<![\\w.%+-])[\\w.%+-]++@(?:[A-Za-z0-9-]++\\.)++[A-Za-z]{2,}+";

    private static final List<Rule> RULES = List.of(
            new Rule(PEM_PRIVATE_KEY, MASK),
            new Rule(BASE64_KEY, MASK),
            new Rule(JWT, MASK_WITH_PREFIX),
            new Rule(AUTHORIZATION, "$1 " + MASK),
            new Rule(COOKIE_HEADER, MASK_WITH_PREFIX),
            new Rule(cookieField(), MASK_WITH_PREFIX),
            new Rule(VISITOR_SESSION, MASK),
            new Rule(MEMBER_SESSION, MASK),
            new Rule(sensitiveField(), MASK_WITH_PREFIX),
            new Rule(RANDOM_VALUE, MASK),
            new Rule(URI_USER_INFO, MASK_WITH_PREFIX + "@"),
            new Rule(EMAIL, MASK)
    );

    public static String mask(final String text) {
        String masked = text;

        for (final Rule rule : RULES) {
            masked = rule.apply(masked);
        }

        return masked;
    }

    // 다음 필드 이름 앞까지만 탐색해 긴 로그의 반복 탐색 방지
    private static String cookieField() {
        final String nextField = "[,\\s][ \\t]{0,4}[\"']?[\\w.-]++[\"']?[=:]";
        final String anyValue = "(?:(?!" + nextField + ")[^;\\r\\n])*+;[ \\t]*+";
        final String lastValue = "[^;,\\s\\])}]*+";
        final String notNullOrQuoted = "(?!null\\b|[ \\t\\r\\n]*+\\\\?[\"'])";

        return "(?i)(cookie(?:\\\\?\")?[ \\t]*+[=:][ \\t]*+)" + notNullOrQuoted + "(?:" + anyValue + ")*+" + lastValue;
    }

    private static String sensitiveField() {
        final String name = "(?:token|secret|password)(?:\\[value)?|passwd|private[_-]?key|api[_-]?key"
                + "|credentials?|authorization|cookie|jwt|encrypted[_-]?response";
        final String separator = "(?:\\\\?[\"'])?[ \\t]*+[=:](?:[ \\t\\r\\n]*+(?=\\\\?[\"'])|[ \\t]*+)";
        final String notNull = "(?!null(?:[,\\])}\\s]|\\z))";
        final String doubleQuotedValue = "\"[^\"\\\\]*+(?:\\\\.[^\"\\\\]*+)*+\"";
        final String escapedQuotedValue = "\\\\\"[^\"\\\\]*+"
                + "(?:\\\\(?:[^\"\\\\]|\\\\(?:\\\\.|[^\"\\\\]))[^\"\\\\]*+)*+\\\\\"";
        final String singleQuotedValue = "'[^'\\\\]*+(?:\\\\.[^'\\\\]*+)*+'";
        final String plainValue = "\\S(?:[^\\r\\n\\])},& \\t]|[ \\t]++(?![\\w.-]+=)|,(?![ \\t]++[\\w.-]+=)"
                + "|&(?![\\w.-]+=)|[\\])}]++(?![,\\s.]|\\z))*+";

        return "(?i)((?:" + name + ")" + separator + ")" + notNull + "(?:" + doubleQuotedValue + "|"
                + escapedQuotedValue + "|" + singleQuotedValue + "|" + plainValue + ")";
    }

    private record Rule(Pattern pattern, String replacement) {

        private Rule(final String regex, final String replacement) {
            this(Pattern.compile(regex), replacement);
        }

        private String apply(final String text) {
            return pattern.matcher(text).replaceAll(replacement);
        }
    }
}
