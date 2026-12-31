package framey.monitoring.logging;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

class SensitiveDataMaskerTest {

    private static final String BASE64 = "Ab1+/".repeat(60);

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Properties[privateKey=abc, ttl=PT30M]            | Properties[privateKey=***, ttl=PT30M]
            Auth[internal=Internal[secret=abc], ttl=PT1S]    | Auth[internal=Internal[secret=***], ttl=PT1S]
            Request[password=a,b)c d, name=kim]              | Request[password=***, name=kim]
            VisitorToken[value=abc, idleTimeout=PT30M]       | VisitorToken[value=***, idleTimeout=PT30M]
            token=abc userId=1                               | token=*** userId=1
            {"refreshToken":"a\\"b","memberId":1}            | {"refreshToken":***,"memberId":1}
            GET /login?token=abc&page=1                      | GET /login?token=***&page=1
            X-Internal-Secret: abc                           | X-Internal-Secret: ***
            amqp://guest:pw1234@rabbitmq:5672                | amqp://guest:***@rabbitmq:5672
            Key (email)=(user.name@example.com) exists       | Key (email)=(***) exists
            """)
    @DisplayName("민감한 필드의 값만 가리고 나머지 정보는 그대로 남긴다")
    void masksSensitiveFields(final String text, final String expected) {
        assertThat(SensitiveDataMasker.mask(text)).isEqualTo(expected);
    }

    @Test
    @DisplayName("필드 이름 없이 출력해도 토큰과 개인키를 형식으로 찾아 가린다")
    void masksSecretsWithoutFieldName() {
        final String jwt = "eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiIxIn0.c2lnbmF0dXJl";
        final String pem = "-----BEGIN PRIVATE KEY-----\n" + BASE64 + "\n-----END PRIVATE KEY-----";

        assertThat(SensitiveDataMasker.mask("발급 " + jwt + " 완료")).isEqualTo("발급 *** 완료");
        assertThat(SensitiveDataMasker.mask("헤더 Bearer abcdefgh12345678 확인")).isEqualTo("헤더 Bearer *** 확인");
        assertThat(SensitiveDataMasker.mask("키 " + pem + " 끝")).isEqualTo("키 *** 끝");
        assertThat(SensitiveDataMasker.mask("키 MIIEvQIBADAN" + BASE64)).isEqualTo("키 ***");
    }

    @Test
    @DisplayName("Refresh Token처럼 32바이트 난수로 만든 토큰을 가린다")
    void masksOpaqueToken() {
        final String token = "ANt0" + "b".repeat(39);

        assertThat(SensitiveDataMasker.mask("발급 " + token)).doesNotContain(token);
    }

    @Test
    @DisplayName("작은따옴표로 감싼 민감 값의 공백과 구분자도 가린다")
    void masksSingleQuotedValues() {
        assertThat(SensitiveDataMasker.mask("password='first name=hidden' userId=1"))
                .isEqualTo("password=*** userId=1");
    }

    @Test
    @DisplayName("필드명 없는 짧은 Basic 인증 값도 가린다")
    void masksShortBasicCredentials() {
        assertThat(SensitiveDataMasker.mask("인증 Basic dTpw 완료"))
                .isEqualTo("인증 Basic *** 완료");
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "A", "0", "_", "-"})
    @DisplayName("FRAMEY 토큰은 문자 종류 조합과 무관하게 가린다")
    void masksFrameyTokensRegardlessOfCharacterComposition(final String character) {
        final String secret = character.repeat(43);
        final String visitorToken = "visitor_" + secret;
        final String refreshToken = "550e8400-e29b-41d4-a716-446655440000." + secret;

        assertThat(SensitiveDataMasker.mask("발급 " + visitorToken + " 완료")).isEqualTo("발급 *** 완료");
        assertThat(SensitiveDataMasker.mask("발급 " + refreshToken + " 완료")).isEqualTo("발급 *** 완료");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Cookie: a=one; b=two; c=three",
            "cookie: a=one; b=two; c=three",
            "Set-Cookie: session=abc; Path=/; HttpOnly; Secure"
    })
    @DisplayName("쿠키 헤더 전체를 가리고 다음 줄은 유지한다")
    void masksEntireCookieHeader(final String header) {
        final String name = header.substring(0, header.indexOf(':') + 1);

        assertThat(SensitiveDataMasker.mask(header + "\nX-Request-Id: 123"))
                .isEqualTo(name + " ***\nX-Request-Id: 123");

        assertThat(SensitiveDataMasker.mask(header + "\r\nX-Request-Id: 123"))
                .isEqualTo(name + " ***\r\nX-Request-Id: 123");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            cookie=a=one; b=two; c=three userId=1          | cookie=*** userId=1
            Request[cookie=a=one; b=two, name=kim]         | Request[cookie=***, name=kim]
            headers={cookie=[a=one; b=two], host=[framey]} | headers={cookie=***], host=[framey]}
            {"cookie":["a=one; b=two"],"memberId":1}       | {"cookie":***],"memberId":1}
            {"cookie":"a=one; b=two","memberId":1}         | {"cookie":***,"memberId":1}
            Request[cookie=abc, name=kim]                  | Request[cookie=***, name=kim]
            Request[cookie=null, name=kim]                 | Request[cookie=null, name=kim]
            """)
    @DisplayName("필드로 기록한 쿠키도 여러 값을 모두 가리고 다음 필드는 유지한다")
    void masksEveryCookieInField(final String text, final String expected) {
        assertThat(SensitiveDataMasker.mask(text)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[SUCCESS] 토큰 재발급 | elapsed=17ms",
            "BusinessException 발생! errorCode=AUTH-005",
            "MemberTokenResponse[accessTokenExpiresIn=1800, accessTokenTtl=PT30M]",
            "Request[refreshToken=null, memberId=1]",
            "sessionId=550e8400-e29b-41d4-a716-446655440000",
            "at framey.member.application.service.session.MemberSessionService.rotate(MemberSessionService.java:42)",
            "Unrecognized token 'broken': was expecting JSON"
    })
    @DisplayName("민감하지 않은 로그는 바꾸지 않는다")
    void keepsOrdinaryLogs(final String text) {
        assertThat(SensitiveDataMasker.mask(text)).isEqualTo(text);
    }

    @Test
    @DisplayName("여러 줄 JSON에서도 따옴표로 시작하는 민감 값을 가린다")
    void masksMultilineJsonValue() {
        assertThat(SensitiveDataMasker.mask("{\"password\":\n \"secret-value\"}"))
                .isEqualTo("{\"password\":\n ***}");
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", "\n ", "\r\n\t"})
    @DisplayName("쿠키 필드와 따옴표 값 사이에 공백이나 줄바꿈이 있어도 값을 가린다")
    void masksQuotedCookieAfterWhitespace(final String whitespace) {
        assertThat(SensitiveDataMasker.mask("{\"cookie\":" + whitespace + "\"a=one; b=two\",\"memberId\":1}"))
                .isEqualTo("{\"cookie\":" + whitespace + "***,\"memberId\":1}");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "abc def=ghi",
            "a=one; b=two three",
            "abc\\\\\\\" def=ghi",
            "abc def=ghi\\\\\\\\"
    })
    @DisplayName("이스케이프된 따옴표로 감싼 값도 전체를 가리고 다음 필드는 유지한다")
    void masksEscapedQuotedValue(final String value) {
        assertThat(SensitiveDataMasker.mask("{\\\"password\\\":\\\"" + value + "\\\",\\\"memberId\\\":1}"))
                .isEqualTo("{\\\"password\\\":***,\\\"memberId\\\":1}");
        assertThat(SensitiveDataMasker.mask("{\\\"cookie\\\":\\\"" + value + "\\\",\\\"memberId\\\":1}"))
                .isEqualTo("{\\\"cookie\\\":***,\\\"memberId\\\":1}");
    }

    @ParameterizedTest
    @ValueSource(ints = {100, 101, 1_000})
    @DisplayName("사용자명 길이와 관계없이 접속 주소의 비밀번호를 가린다")
    void masksUriPasswordRegardlessOfUsernameLength(final int length) {
        final String prefix = "amqp://" + "u".repeat(length) + ":";

        assertThat(SensitiveDataMasker.mask(prefix + "pw@rabbitmq:5672")).isEqualTo(prefix + "***@rabbitmq:5672");
    }

    @Test
    @DisplayName("token: 뒤 줄바꿈 다음의 스택 트레이스 줄은 값으로 가리지 않는다")
    void keepsStackTraceAfterSensitiveFieldName() {
        final String text = "invalid token:\n  at com.example.Foo.bar(Foo.java:1)";

        assertThat(SensitiveDataMasker.mask(text)).isEqualTo(text);
    }

    @Test
    @DisplayName("다른 글자와 하이픈으로 이어진 JWT도 앞 글자만 남기고 가린다")
    void masksJwtAfterHyphenatedPrefix() {
        assertThat(SensitiveDataMasker.mask("cache-eyJhbGci.eyJzdWIi.c2ln hit"))
                .isEqualTo("cache-*** hit");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "a", "a-", "token=", "cookie=", "cookie= ", "cookie=a;", "a@", "token=a ", "eyJ", "eyJ-",
            "://a:", "://", "\\\"", "\\", "token=\\\"", "cookie= \"", "])}"
    })
    @DisplayName("아주 긴 로그도 짧은 시간 안에 처리한다")
    void handlesLongText(final String fragment) {
        final String text = "token=\"" + fragment.repeat(20_000);

        assertTimeoutPreemptively(Duration.ofSeconds(3), () -> SensitiveDataMasker.mask(text));
        assertTimeoutPreemptively(Duration.ofSeconds(3), () -> SensitiveDataMasker.mask(fragment.repeat(20_000)));
    }

    @Test
    @DisplayName("긴 괄호 구간 뒤에 구분자가 아닌 문자가 와도 짧은 시간 안에 처리한다")
    void handlesLongBracketRunFollowedByOtherCharacter() {
        final String text = "token=x" + "]".repeat(20_000) + "z";

        assertTimeoutPreemptively(Duration.ofSeconds(3), () -> SensitiveDataMasker.mask(text));
    }
}
