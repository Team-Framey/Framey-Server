package framey.security.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;

import framey.security.domain.model.AuthPrincipal;
import framey.security.application.port.out.session.MemberSessionValidator;
import framey.security.application.port.out.session.VisitorSessionValidator;
import framey.security.domain.model.AuthenticatedVisitor;
import framey.security.presentation.AuthUser;
import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;

import jakarta.servlet.Filter;

@SpringBootTest(
        classes = AuthSecurityTest.TestApplication.class,
        properties = {
                "framey.auth.public-paths=/public/**",
                "framey.auth.visitor.paths=/shared/**",
                "framey.auth.internal.secret=test-internal-secret"
        }
)
class AuthSecurityTest {

    private static final long ACTIVE = 1L;
    private static final long REVOKED = 2L;
    private static final long UNAVAILABLE = 3L;
    private static final KeyPair KEYS = keyPair();

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @DynamicPropertySource
    static void publicKey(final DynamicPropertyRegistry registry) {
        registry.add("framey.auth.jwt.public-key",
                () -> Base64.getEncoder().encodeToString(KEYS.getPublic().getEncoded()));
    }

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
    }

    @Test
    @DisplayName("비회원은 공개 경로를 토큰 없이 호출할 수 있다")
    void visitorCanAccessPublicPath() throws Exception {
        mockMvc.perform(get("/public/ping")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("공개 경로는 잘못된 토큰이나 세션 서버 장애의 영향을 받지 않는다")
    void publicPathIgnoresToken() throws Exception {
        mockMvc.perform(get("/public/ping").header(HttpHeaders.AUTHORIZATION, "Bearer broken"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/public/ping").header(HttpHeaders.AUTHORIZATION, bearer(UNAVAILABLE)))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("보호 경로를 토큰 없이 호출하면 401 CM-006으로 응답한다")
    void protectedPathRequiresToken() throws Exception {
        mockMvc.perform(get("/private/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("CM-006"));
    }

    @Test
    @DisplayName("활성 세션의 토큰이면 회원 식별자를 주입한다")
    void activeSessionIsAuthenticated() throws Exception {
        mockMvc.perform(get("/private/me").header(HttpHeaders.AUTHORIZATION, bearer(ACTIVE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(ACTIVE));
    }

    @Test
    @DisplayName("폐기된 세션의 토큰은 401로 거부한다")
    void revokedSessionIsRejected() throws Exception {
        mockMvc.perform(get("/private/me").header(HttpHeaders.AUTHORIZATION, bearer(REVOKED)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("만료, 다른 대상, 다른 키로 서명한 토큰은 401로 거부한다")
    void invalidTokensAreRejected() throws Exception {
        final Instant now = Instant.now();
        final List<String> tokens = List.of(
                token(
                        KEYS,
                        "framey-api",
                        now.minusSeconds(3600),
                        now.minusSeconds(1800)
                ),
                token(
                        KEYS,
                        "other-api",
                        now,
                        now.plusSeconds(900)
                ),
                token(
                        keyPair(),
                        "framey-api",
                        now,
                        now.plusSeconds(900)
                )
        );

        for (final String token : tokens) {
            mockMvc.perform(get("/private/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    @DisplayName("세션을 확인할 수 없으면 503 CM-007로 응답한다")
    void unavailableSessionCheck() throws Exception {
        mockMvc.perform(get("/private/me").header(HttpHeaders.AUTHORIZATION, bearer(UNAVAILABLE)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("CM-007"));
    }

    @Test
    @DisplayName("비회원 허용 경로는 비회원과 회원을 모두 인증한다")
    void sharedPathAcceptsVisitorAndMember() throws Exception {
        mockMvc.perform(get("/shared/who").header(HttpHeaders.AUTHORIZATION, "Bearer " + visitorToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value("AuthenticatedVisitor"));
        mockMvc.perform(get("/shared/who").header(HttpHeaders.AUTHORIZATION, bearer(ACTIVE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value("AuthenticatedMember"));
        mockMvc.perform(get("/shared/who")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("비회원 토큰은 허용 경로 밖이나 회원 전용 파라미터에서 403로 거부한다")
    void visitorCannotActAsMember() throws Exception {
        final String authorization = "Bearer " + visitorToken();

        mockMvc.perform(get("/private/me").header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH-004"));
        mockMvc.perform(get("/shared/member").header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH-004"));
    }

    @Test
    void expiredAccessTokenHasDistinctCode() throws Exception {
        final Instant now = Instant.now();
        final String expired = token(
                KEYS,
                "framey-api",
                now.minusSeconds(901),
                now.minusSeconds(1)
        );
        mockMvc.perform(get("/private/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH-007"));
    }

    @Test
    void missingVisitorSessionIsNotForbidden() throws Exception {
        mockMvc.perform(get("/private/me").header(HttpHeaders.AUTHORIZATION, "Bearer visitor_missing"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH-006"));
    }

    @Test
    void acceptsCaseInsensitiveBearerScheme() throws Exception {
        mockMvc.perform(get("/shared/who").header(HttpHeaders.AUTHORIZATION, "bearer   " + visitorToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value("AuthenticatedVisitor"));
    }

    @Test
    void rejectsDuplicateAuthorizationHeaders() throws Exception {
        final String authorization = bearer(ACTIVE);
        mockMvc.perform(get("/private/me").header(HttpHeaders.AUTHORIZATION, authorization, authorization))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/internal/probe", "/api/v1/probe/internal/session"})
    @DisplayName("내부 경로는 로그인 토큰이 있어도 내부 시크릿이 정확히 하나일 때만 허용한다")
    void internalPathRequiresExactlyOneSecret(final String path) throws Exception {
        mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, bearer(ACTIVE)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH-010"))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
        mockMvc.perform(get(path).header("X-Internal-Secret", "test-internal-secret", "duplicate"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get(path).header("X-Internal-Secret", "test-internal-secret"))
                .andExpect(status().isOk());
    }

    private String visitorToken() {
        final String token = "visitor_" + UUID.randomUUID();
        context.getBean(FakeVisitorSessions.class).register(token);
        return token;
    }

    private static String bearer(final long memberId) {
        final Instant now = Instant.now();
        return "Bearer " + token(
                KEYS,
                "framey-api",
                memberId,
                now,
                now.plusSeconds(900)
        );
    }

    private static String token(
            final KeyPair keys,
            final String audience,
            final Instant issuedAt,
            final Instant expiresAt
    ) {
        return token(
                keys,
                audience,
                ACTIVE,
                issuedAt,
                expiresAt
        );
    }

    private static String token(
            final KeyPair keys,
            final String audience,
            final long memberId,
            final Instant issuedAt,
            final Instant expiresAt
    ) {
        final RSAKey key = new RSAKey.Builder((RSAPublicKey)keys.getPublic())
                .privateKey((RSAPrivateKey)keys.getPrivate())
                .build();
        final JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(String.valueOf(memberId))
                .claim("sid", UUID.randomUUID().toString())
                .issuer("framey-member")
                .audience(List.of(audience))
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .build();
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)))
                .encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claims))
                .getTokenValue();
    }

    private static KeyPair keyPair() {
        try {
            final KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import(ProbeController.class)
    static class TestApplication {

        @Bean
        FakeVisitorSessions visitorSessionValidator() {
            return new FakeVisitorSessions();
        }

        @Bean
        MemberSessionValidator memberSessionValidator() {
            return member -> {
                if (member.memberId() == UNAVAILABLE) {
                    throw new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE);
                }
                return member.memberId() == ACTIVE;
            };
        }
    }

    static class FakeVisitorSessions implements VisitorSessionValidator {

        private final Set<String> tokens = ConcurrentHashMap.newKeySet();

        void register(final String token) {
            tokens.add(token);
        }

        @Override
        public boolean isActive(final String token) {
            return tokens.contains(token);
        }

        @Override
        public Optional<AuthenticatedVisitor> authenticate(final String token) {
            return isActive(token)
                    ? Optional.of(new AuthenticatedVisitor(UUID.randomUUID()))
                    : Optional.empty();
        }
    }

    @RestController
    static class ProbeController {

        @GetMapping({"/internal/probe", "/api/v1/probe/internal/session"})
        String internal() {
            return "ok";
        }

        @GetMapping("/public/ping")
        String ping() {
            return "pong";
        }

        @GetMapping("/shared/who")
        String who(@AuthUser final AuthPrincipal principal) {
            return "\"" + principal.getClass().getSimpleName() + "\"";
        }

        @GetMapping("/shared/member")
        Long sharedMember(@AuthUser final Long memberId) {
            return memberId;
        }

        @GetMapping("/private/me")
        Long me(@AuthUser final Long memberId) {
            return memberId;
        }
    }
}
