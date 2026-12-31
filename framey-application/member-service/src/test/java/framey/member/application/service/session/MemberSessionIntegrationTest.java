package framey.member.application.service.session;

import com.jayway.jsonpath.JsonPath;

import framey.member.application.dto.session.IssuedMemberToken;
import framey.member.application.port.out.session.MemberSessionStore;
import framey.member.application.port.out.session.UsedRefreshTokenStore;
import framey.member.infrastructure.scheduler.ReissueResponseCleanupScheduler;
import framey.security.domain.model.AuthenticatedMember;
import framey.security.infrastructure.client.HttpMemberSessionValidator;
import framey.web.exception.BusinessException;

import jakarta.servlet.Filter;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class MemberSessionIntegrationTest {

    @Autowired
    private MemberSessionService service;

    @Autowired
    private ReissueResponseCleanupScheduler scheduler;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private JwtDecoder jwtDecoder;

    @Autowired
    private WebApplicationContext context;

    @Value("${framey.auth.internal.secret}")
    private String internalSecret;

    @LocalServerPort
    private int port;

    @Autowired
    private MemberSessionStore sessionStore;

    @Autowired
    private UsedRefreshTokenStore usedTokenStore;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private MockMvc mockMvc;
    private Long memberId;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();

        memberId = jdbc.sql("""
                INSERT INTO members (onboarding_completed, created_at, updated_at)
                VALUES (true, now(), now()) RETURNING member_id
                """).query(Long.class).single();
    }

    @AfterEach
    void tearDown() {
        jdbc.sql("DELETE FROM member_sessions WHERE member_id = :id").param("id", memberId).update();
        jdbc.sql("DELETE FROM members WHERE member_id = :id").param("id", memberId).update();
    }

    @Test
    @DisplayName("발급한 Access Token은 회원과 세션을 담고 세션은 30일 뒤 만료된다")
    void issuesTokens() {
        final IssuedMemberToken issued = service.issueMemberToken(memberId);

        final var jwt = jwtDecoder.decode(issued.accessToken());

        assertThat(jwt.getId()).isNotBlank();
        assertThat(jwt.getSubject()).isEqualTo(memberId.toString());
        assertThat(jwt.getClaimAsString("sid")).isEqualTo(sessionId(issued).toString());
        assertThat(number(issued, "extract(epoch from expires_at - last_used_at) / 86400")).isEqualTo(30);
    }

    @Test
    @DisplayName("재발급하면 두 토큰을 바꾸고 세션 만료를 30일로 연장한다")
    void rotatesToken() {
        final IssuedMemberToken issued = service.issueMemberToken(memberId);
        jdbc.sql("""
                UPDATE member_sessions SET last_used_at = now() - interval '29 days',
                    expires_at = now() + interval '1 day' WHERE session_id = :id
                """).param("id", sessionId(issued)).update();

        final IssuedMemberToken reissued = service.reissueMemberToken(issued.refreshToken(), UUID.randomUUID());

        assertThat(reissued.accessToken()).isNotEqualTo(issued.accessToken());
        assertThat(reissued.refreshToken()).isNotEqualTo(issued.refreshToken());
        assertThat(sessionId(reissued)).isEqualTo(sessionId(issued));
        assertThat(number(issued, "round(extract(epoch from expires_at - now()) / 86400)")).isEqualTo(30);
    }

    @Test
    @DisplayName("같은 요청 ID로 10초 안에 재시도하면 처음 발급한 토큰을 그대로 돌려준다")
    void returnsSameResponseForRetry() {
        final IssuedMemberToken issued = service.issueMemberToken(memberId);
        final UUID requestId = UUID.randomUUID();

        final IssuedMemberToken first = service.reissueMemberToken(issued.refreshToken(), requestId);

        assertThat(service.reissueMemberToken(issued.refreshToken(), requestId)).isEqualTo(first);
        assertThat(revokeReason(issued)).isNull();
    }

    @Test
    @DisplayName("같은 재발급 요청이 동시에 들어와도 같은 토큰을 돌려준다")
    void returnsSameResponseForConcurrentRequests() {
        final IssuedMemberToken issued = service.issueMemberToken(memberId);
        final UUID requestId = UUID.randomUUID();

        final var results = runTogether(Collections.nCopies(4,
                () -> service.reissueMemberToken(issued.refreshToken(), requestId)));

        assertThat(results.stream().map(CompletableFuture::join).distinct()).hasSize(1);
    }

    @RepeatedTest(5)
    @DisplayName("같은 토큰을 서로 다른 요청 ID로 동시에 보내면 한 번만 발급하고 세션을 폐기한다")
    void issuesOnceForConcurrentRequestsWithDifferentIds() {
        final IssuedMemberToken issued = service.issueMemberToken(memberId);

        final var results = runTogether(Collections.nCopies(4,
                () -> service.reissueMemberToken(issued.refreshToken(), UUID.randomUUID())));

        assertThat(results.stream().filter(CompletableFuture::isCompletedExceptionally)
                .map(CompletableFuture::exceptionNow))
                .hasSize(3)
                .allSatisfy(MemberSessionIntegrationTest::assertInactive);

        assertThat(revokeReason(issued)).isEqualTo("TOKEN_REUSED");
    }

    @RepeatedTest(10)
    @DisplayName("재발급과 로그아웃이 동시에 들어와도 세션은 로그아웃 상태로 끝난다")
    void keepsLogoutDuringConcurrentReissue() {
        final IssuedMemberToken issued = service.issueMemberToken(memberId);

        final var results = runTogether(List.of(
                () -> service.reissueMemberToken(issued.refreshToken(), UUID.randomUUID()),
                () -> {
                    service.logout(sessionId(issued));
                    return null;
                }));

        assertThat(results.getLast()).isCompleted();
        if (results.getFirst().isCompletedExceptionally()) {
            assertInactive(results.getFirst().exceptionNow());
        } else {
            assertInactive(results.getFirst().join().refreshToken(), UUID.randomUUID());
        }
        assertThat(revokeReason(issued)).isEqualTo("LOGOUT");
        assertThat(service.isActive(sessionId(issued), memberId)).isFalse();
    }

    @Test
    @DisplayName("이미 사용한 토큰을 다른 요청 ID로 보내면 세션을 폐기한다")
    void revokesSessionWhenTokenReused() {
        final IssuedMemberToken issued = service.issueMemberToken(memberId);
        final IssuedMemberToken reissued = service.reissueMemberToken(issued.refreshToken(), UUID.randomUUID());

        assertInactive(issued.refreshToken(), UUID.randomUUID());

        assertThat(revokeReason(issued)).isEqualTo("TOKEN_REUSED");
        assertInactive(reissued.refreshToken(), UUID.randomUUID());
    }

    @Test
    @DisplayName("10초가 지난 재시도는 같은 요청 ID여도 세션을 폐기한다")
    void revokesSessionWhenRetryWindowPassed() {
        final IssuedMemberToken issued = service.issueMemberToken(memberId);
        final UUID requestId = UUID.randomUUID();
        service.reissueMemberToken(issued.refreshToken(), requestId);
        expireRetryWindow(issued);

        assertInactive(issued.refreshToken(), requestId);

        assertThat(revokeReason(issued)).isEqualTo("TOKEN_REUSED");
    }

    @Test
    @DisplayName("발급한 적 없는 토큰은 거부하지만 세션은 폐기하지 않는다")
    void keepsSessionForUnknownToken() {
        final IssuedMemberToken issued = service.issueMemberToken(memberId);

        assertInactive(sessionId(issued) + "." + "A".repeat(43), UUID.randomUUID());
        assertInactive("broken", UUID.randomUUID());

        assertThat(revokeReason(issued)).isNull();
        assertThat(service.isActive(sessionId(issued), memberId)).isTrue();
    }

    @Test
    @DisplayName("만료된 세션은 재발급하지 않고 비활성으로 처리한다")
    void rejectsExpiredSession() {
        final IssuedMemberToken issued = service.issueMemberToken(memberId);
        jdbc.sql("""
                UPDATE member_sessions SET last_used_at = now() - interval '31 days',
                    expires_at = now() - interval '1 day' WHERE session_id = :id
                """).param("id", sessionId(issued)).update();

        assertInactive(issued.refreshToken(), UUID.randomUUID());
        assertThat(service.isActive(sessionId(issued), memberId)).isFalse();
    }

    @Test
    @DisplayName("다른 서비스는 내부 API로 회원 세션의 활성 여부를 확인한다")
    void checksSessionFromOtherService() {
        final IssuedMemberToken issued = service.issueMemberToken(memberId);
        final var validator = new HttpMemberSessionValidator(RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .defaultHeader("X-Internal-Secret", internalSecret).build());

        assertThat(validator.isActive(new AuthenticatedMember(memberId, sessionId(issued)))).isTrue();
        assertThat(validator.isActive(new AuthenticatedMember(memberId + 1, sessionId(issued)))).isFalse();
    }

    @Test
    @DisplayName("로그아웃하면 현재 기기 세션만 폐기하고 같은 토큰의 다음 요청을 거부한다")
    void logsOutCurrentSession() throws Exception {
        final IssuedMemberToken current = service.issueMemberToken(memberId);
        final IssuedMemberToken other = service.issueMemberToken(memberId);

        logout(current).andExpect(status().isOk());

        assertThat(revokeReason(current)).isEqualTo("LOGOUT");
        assertThat(service.isActive(sessionId(other), memberId)).isTrue();
        logout(current).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH-005"));
    }

    @Test
    @DisplayName("재발급 API는 Access Token 없이 호출할 수 있고 입력이 잘못되면 400으로 거부한다")
    void reissuesThroughApi() throws Exception {
        final IssuedMemberToken issued = service.issueMemberToken(memberId);

        final String body = reissue(issued.refreshToken(), UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessTokenExpiresIn").value(1800))
                .andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<String>read(body, "$.data.refreshToken")).isNotEqualTo(issued.refreshToken());
        reissue(issued.refreshToken(), "00000000-0000-1000-8000-000000000000").andExpect(status().isBadRequest());
        reissue(issued.refreshToken(), "broken").andExpect(status().isBadRequest());
        reissue("", UUID.randomUUID().toString()).andExpect(status().isBadRequest());
        reissue("broken", UUID.randomUUID().toString()).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("탈퇴 처리는 회원의 모든 기기 세션을 폐기한다")
    void revokesAllSessions() {
        final IssuedMemberToken first = service.issueMemberToken(memberId);
        final IssuedMemberToken second = service.issueMemberToken(memberId);

        service.revokeAll(memberId);

        assertThat(revokeReason(first)).isEqualTo("MEMBER_WITHDRAWN");
        assertThat(revokeReason(second)).isEqualTo("MEMBER_WITHDRAWN");
    }

    @Test
    @DisplayName("정리 작업은 만료된 응답만 비우고 사용 이력은 남겨 재사용을 계속 감지한다")
    void clearsExpiredResponses() {
        final IssuedMemberToken issued = service.issueMemberToken(memberId);
        final UUID requestId = UUID.randomUUID();
        service.reissueMemberToken(issued.refreshToken(), requestId);
        scheduler.cleanUp();

        assertThat(storedResponses(issued)).isEqualTo(1);
        expireRetryWindow(issued);

        scheduler.cleanUp();

        assertThat(storedResponses(issued)).isZero();
        assertInactive(issued.refreshToken(), requestId);
        assertThat(revokeReason(issued)).isEqualTo("TOKEN_REUSED");
    }

    @Test
    @DisplayName("정리는 재발급이 잠근 세션을 건너뛰고 다른 세션만 처리하여 최초 응답을 보존한다")
    void preservesRetryResponseWhileSessionIsLocked() {
        final IssuedMemberToken issued = service.issueMemberToken(memberId);
        final UUID requestId = UUID.randomUUID();
        final IssuedMemberToken first = service.reissueMemberToken(issued.refreshToken(), requestId);
        final IssuedMemberToken other = service.issueMemberToken(memberId);
        service.reissueMemberToken(other.refreshToken(), UUID.randomUUID());
        final Instant cleanupAt = Instant.now().plusSeconds(30);

        final IssuedMemberToken retried = transactionTemplate.execute(status -> {
            assertThat(sessionStore.findByIdForUpdate(sessionId(issued))).isPresent();

            final CompletableFuture<Integer> cleanup = CompletableFuture.supplyAsync(() ->
                    transactionTemplate.execute(cleanupStatus -> usedTokenStore.clearExpiredResponses(cleanupAt)));
            assertThat(cleanup.orTimeout(5, TimeUnit.SECONDS).join()).isPositive();
            assertThat(storedResponses(issued)).isEqualTo(1);
            assertThat(storedResponses(other)).isZero();

            return service.reissueMemberToken(issued.refreshToken(), requestId);
        });

        assertThat(retried).isEqualTo(first);
        assertThat(revokeReason(issued)).isNull();
        assertThat(service.isActive(sessionId(issued), memberId)).isTrue();

        transactionTemplate.executeWithoutResult(status -> usedTokenStore.clearExpiredResponses(cleanupAt));

        assertThat(storedResponses(issued)).isZero();
    }

    private ResultActions logout(final IssuedMemberToken token) throws Exception {
        return mockMvc.perform(post("/api/v1/members/auth/logout")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token.accessToken()));
    }

    private ResultActions reissue(final String refreshToken, final String requestId) throws Exception {
        return mockMvc.perform(post("/api/v1/members/auth/reissue")
                .header("Idempotency-Key", requestId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + refreshToken + "\"}"));
    }

    private void assertInactive(final String refreshToken, final UUID requestId) {
        assertThatThrownBy(() -> service.reissueMemberToken(refreshToken, requestId))
                .satisfies(MemberSessionIntegrationTest::assertInactive);
    }

    private static void assertInactive(final Throwable failure) {
        assertThat(failure).isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException)e).getErrorCode().getValue()).isEqualTo("AUTH-005");
    }

    private static List<CompletableFuture<IssuedMemberToken>> runTogether(
            final List<Supplier<IssuedMemberToken>> tasks
    ) {
        final CountDownLatch start = new CountDownLatch(1);
        final var results = tasks.stream()
                .map(task -> CompletableFuture.supplyAsync(() -> {
                    try {
                        start.await();
                    } catch (InterruptedException e) {
                        throw new IllegalStateException(e);
                    }
                    return task.get();
                }, command -> new Thread(command).start())).toList();
        start.countDown();

        CompletableFuture.allOf(results.toArray(CompletableFuture[]::new))
                .handle((result, failure) -> null)
                .orTimeout(30, TimeUnit.SECONDS)
                .join();

        return results;
    }

    private void expireRetryWindow(final IssuedMemberToken token) {
        jdbc.sql("""
                UPDATE used_refresh_tokens SET used_at = now() - interval '20 seconds',
                    retry_until = now() - interval '10 seconds' WHERE session_id = :id
                """).param("id", sessionId(token)).update();
    }

    private int storedResponses(final IssuedMemberToken token) {
        return jdbc.sql("SELECT count(encrypted_response) FROM used_refresh_tokens WHERE session_id = :id")
                .param("id", sessionId(token)).query(Integer.class).single();
    }

    private String revokeReason(final IssuedMemberToken token) {
        return (String)jdbc.sql("SELECT revoke_reason FROM member_sessions WHERE session_id = :id")
                .param("id", sessionId(token)).query().singleRow().get("revoke_reason");
    }

    private int number(final IssuedMemberToken token, final String expression) {
        return jdbc.sql("SELECT (" + expression + ")::int FROM member_sessions WHERE session_id = :id")
                .param("id", sessionId(token)).query(Integer.class).single();
    }

    private static UUID sessionId(final IssuedMemberToken token) {
        return UUID.fromString(token.refreshToken().substring(0, token.refreshToken().indexOf('.')));
    }
}
