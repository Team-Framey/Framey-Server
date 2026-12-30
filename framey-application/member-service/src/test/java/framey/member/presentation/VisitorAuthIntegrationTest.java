package framey.member.presentation;

import com.jayway.jsonpath.JsonPath;

import framey.security.application.port.out.token.SecretProvider;
import framey.security.infrastructure.client.HttpVisitorSessionValidator;
import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;

import jakarta.servlet.Filter;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.WebApplicationContext;

import java.time.Duration;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "framey.auth.visitor.issue-limit=2"
)
@ActiveProfiles("test")
class VisitorAuthIntegrationTest {

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private StringRedisTemplate redisTemplate;
    @Autowired
    private SecretProvider secretProvider;
    @Value("${framey.auth.internal.secret}")
    private String internalSecret;
    @LocalServerPort
    private int port;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
    }

    @Test
    @DisplayName("로그인 없이 비회원 토큰을 발급하고 해시 키를 30분 TTL로 저장한다")
    void issuesVisitorToken() throws Exception {
        final String token = issueToken();

        assertThat(redisTemplate.hasKey("auth:visitor:" + token)).isFalse();
        assertThat(timeToLive(token)).isBetween(1790L, 1800L);
    }

    @Test
    @DisplayName("같은 IP의 발급 횟수가 한도를 넘으면 429와 Retry-After로 거부하고 다른 IP는 허용한다")
    void limitsIssuePerClient() throws Exception {
        final String clientIp = UUID.randomUUID().toString();
        issueFrom(clientIp).andExpect(status().isOk());
        issueFrom(clientIp).andExpect(status().isOk());

        issueFrom(clientIp)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.code").value("CM-008"));
        issueFrom(UUID.randomUUID().toString()).andExpect(status().isOk());
    }

    @Test
    @DisplayName("다른 서비스의 인증 요청은 비회원 식별자를 돌려주고 만료 시간을 30분으로 연장한다")
    void authenticatesFromOtherService() throws Exception {
        final String token = issueToken();
        redisTemplate.expire(key(token), Duration.ofMinutes(1));

        final var validator = remoteValidator(internalSecret);
        final var first = validator.authenticate(token);

        assertThat(first).isPresent();
        assertThat(timeToLive(token)).isBetween(1790L, 1800L);
        assertThat(validator.authenticate(token)).isEqualTo(first);
    }

    @Test
    @DisplayName("다른 서비스의 상태 조회는 만료 시간을 연장하지 않는다")
    void checksStatusWithoutExtending() throws Exception {
        final String token = issueToken();
        redisTemplate.expire(key(token), Duration.ofMinutes(1));

        assertThat(remoteValidator(internalSecret).isActive(token)).isTrue();
        assertThat(timeToLive(token)).isBetween(1L, 60L);
    }

    @Test
    @DisplayName("만료된 비회원 토큰은 다른 서비스에 비활성으로 응답한다")
    void reportsExpiredToken() throws Exception {
        final String token = issueToken();
        redisTemplate.delete(key(token));

        final var validator = remoteValidator(internalSecret);

        assertThat(validator.isActive(token)).isFalse();
        assertThat(validator.authenticate(token)).isEmpty();
    }

    @Test
    @DisplayName("내부 시크릿이 없거나 다르면 내부 API 호출을 거부한다")
    void protectsInternalApi() throws Exception {
        final String token = issueToken();

        mockMvc.perform(post("/api/v1/visitor/internal/verify")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH-010"));

        assertThatThrownBy(() -> remoteValidator("wrong").authenticate(token))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", CommonErrorCode.SERVICE_UNAVAILABLE);
    }

    @Test
    @DisplayName("회원 API는 토큰이 없거나 만료된 비회원이면 401, 유효한 비회원이면 403으로 거부한다")
    void rejectsVisitorOnMemberApi() throws Exception {
        final String token = issueToken();

        mockMvc.perform(get("/api/v1/members/probe")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/members/probe").header(HttpHeaders.AUTHORIZATION, "Bearer visitor_unknown"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH-006"));
        mockMvc.perform(get("/api/v1/members/probe").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH-004"));
    }

    @Test
    @DisplayName("API 문서는 발급 성공을 인증 없는 200으로 안내하고 내부 API는 노출하지 않는다")
    void documentsPublicApiOnly() throws Exception {
        final String operationPath = "$.paths['/api/v1/visitor/auth'].post";
        final String issuePath = operationPath + ".responses";

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(operationPath + ".security").isEmpty())
                .andExpect(jsonPath(issuePath + "['200']").exists())
                .andExpect(jsonPath(issuePath + "['429']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/visitor/internal/verify']").doesNotExist());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "broken", "1-1-1-1-1", "00000000-0000-0000-0000-00000000000g",
            "000000000000-0000-0000-00000000", "00000000-0000-0000-0000-000000000000\n"
    })
    @DisplayName("손상된 세션을 검증하면 503으로 응답하고 만료 시간을 연장하지 않는다")
    void preservesCorruptedSessionExpiration(final String value) throws Exception {
        final String token = issueToken();
        final String sessionKey = key(token);
        redisTemplate.opsForValue().set(sessionKey, value, Duration.ofMinutes(1));
        final Long expiration = redisTemplate.getExpire(sessionKey, TimeUnit.MILLISECONDS);

        try {
            for (int attempt = 0; attempt < 2; attempt++) {
                mockMvc.perform(post("/api/v1/visitor/internal/verify")
                                .header("X-Internal-Secret", internalSecret)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                        .andExpect(status().isServiceUnavailable());

                assertThat(redisTemplate.getExpire(sessionKey, TimeUnit.MILLISECONDS))
                        .isPositive().isLessThanOrEqualTo(expiration);

                assertThat(redisTemplate.opsForValue().get(sessionKey)).isEqualTo(value);
            }
        } finally {
            redisTemplate.delete(sessionKey);
        }
    }

    @Test
    @DisplayName("대문자로 저장된 비회원 식별자도 인증하고 만료 시간을 30분으로 연장한다")
    void extendsUppercaseVisitorId() throws Exception {
        final String token = issueToken();
        final UUID visitorId = UUID.fromString("abcdefab-cdef-abcd-efab-cdefabcdefab");
        redisTemplate.opsForValue().set(key(token), "ABCDEFAB-CDEF-ABCD-EFAB-CDEFABCDEFAB", Duration.ofMinutes(1));

        try {
            assertThat(remoteValidator(internalSecret).authenticate(token).map(visitor -> visitor.visitorId()))
                    .contains(visitorId);

            assertThat(timeToLive(token)).isBetween(1790L, 1800L);
        } finally {
            redisTemplate.delete(key(token));
        }
    }

    private String issueToken() throws Exception {
        final String body = issueFrom(UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.visitorTokenExpiresIn").value(1800))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.visitorToken");
    }

    private ResultActions issueFrom(final String clientIp) throws Exception {
        return mockMvc.perform(post("/api/v1/visitor/auth").with(request -> {
            request.setRemoteAddr(clientIp);
            return request;
        }));
    }

    private HttpVisitorSessionValidator remoteValidator(final String secret) {
        return new HttpVisitorSessionValidator(RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .defaultHeader("X-Internal-Secret", secret)
                .build());
    }

    private Long timeToLive(final String token) {
        return redisTemplate.getExpire(key(token), TimeUnit.SECONDS);
    }

    private String key(final String token) {
        return "auth:visitor:" + HexFormat.of().formatHex(secretProvider.hash(token));
    }
}
