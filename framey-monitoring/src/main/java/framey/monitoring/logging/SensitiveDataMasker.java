package framey.monitoring.logging;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.regex.Pattern;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class SensitiveDataMasker {

    private static final String MASK = "***";

    private static final List<Rule> RULES = List.of(
            new Rule("(?s)-----BEGIN [A-Z ]*PRIVATE KEY-----.*?(?:-----END [A-Z ]*PRIVATE KEY-----|\\z)", MASK),
            new Rule("\\bMII[\\w+/=]{100,}+", MASK),
            new Rule("\\beyJ[\\w-]++\\.[\\w-]++\\.[\\w-]*+", MASK),
            new Rule("(?i)\\b(Bearer|Basic)\\s++[\\w.~+/=-]++", "$1 " + MASK),
            new Rule("(?i)(\\b(?:set-cookie|cookie)[ \\t]*:[ \\t]*)[^\\r\\n]*+", "$1" + MASK),
            new Rule(cookieField(), "$1" + MASK),
            new Rule("(?<![\\w-])visitor_[A-Za-z0-9_-]{43}(?![\\w-])", MASK),
            new Rule("(?i)(?<![\\w-])[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}"
                    + "\\.[A-Za-z0-9_-]{43}(?![\\w-])", MASK),
            new Rule(sensitiveField(), "$1" + MASK),
            new Rule("(?<![\\w-])(?=[\\w-]*[a-z])(?=[\\w-]*[A-Z])(?=[\\w-]*\\d)[\\w-]{43}(?![\\w-])", MASK),
            new Rule("(://[^\\s/:@]{0,100}:)[^\\s/@]++@", "$1" + MASK + "@"),
            new Rule("(?<![\\w.%+-])[\\w.%+-]++@(?:[A-Za-z0-9-]++\\.)++[A-Za-z]{2,}+", MASK)
    );

    public static String mask(final String text) {
        String masked = text;

        for (final Rule rule : RULES) {
            masked = rule.pattern().matcher(masked).replaceAll(rule.replacement());
        }

        return masked;
    }

    // 다음 필드 이름 앞까지만 탐색해 긴 로그의 반복 탐색 방지
    private static String cookieField() {
        final String nextField = "[,\\s][ \\t]{0,4}[\"']?[\\w.-]++[\"']?[=:]";
        final String anyValue = "(?:(?!" + nextField + ")[^;\\r\\n])*+;[ \\t]*+";
        final String lastValue = "[^;,\\s\\])}]*+";

        return "(?i)(cookie(?:\\\\?\")?[ \\t]*[=:][ \\t]*)(?!null\\b|[\"'])(?:" + anyValue + ")*+" + lastValue;
    }

    private static String sensitiveField() {
        final String name = "(?:token|secret|password)(?:\\[value)?|passwd|private[_-]?key|api[_-]?key"
                + "|credentials?|authorization|cookie|jwt|encrypted[_-]?response";
        final String separator = "(?:\\\\?[\"'])?[ \\t]*+[=:][ \\t]*+";
        final String nullValue = "(?!null(?:[,\\])}\\s]|\\z))";
        final String quotedValue = "\"[^\"\\\\]*+(?:\\\\.[^\"\\\\]*+)*+\"";
        final String singleQuotedValue = "'[^'\\\\]*+(?:\\\\.[^'\\\\]*+)*+'";
        final String plainValue = "\\S.*?(?=,?[ \\t]+[\\w.-]+=|&[\\w.-]+=|[\\])}]+(?:[,\\s.]|\\z)|[\\r\\n]|\\z)";

        return "(?i)((?:" + name + ")" + separator + ")" + nullValue + "(?:" + quotedValue + "|"
                + singleQuotedValue + "|" + plainValue + ")";
    }

    private record Rule(Pattern pattern, String replacement) {

        private Rule(final String regex, final String replacement) {
            this(Pattern.compile(regex), replacement);
        }
    }
}
