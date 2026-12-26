package framey.archive.support;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import jakarta.servlet.Filter;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import framey.archive.application.dto.PresignedUrl;
import framey.archive.application.port.out.ArchiveImageStorage;
import framey.security.application.port.out.session.MemberSessionValidator;
import framey.security.application.port.out.session.VisitorSessionValidator;
import framey.security.domain.model.AuthenticatedVisitor;

/**
 * member-service의 인증 API가 아직 없으므로 토큰 해석과 세션 확인을 mock으로 대신한다.
 */
@SpringBootTest
@ActiveProfiles("test")
public abstract class ArchiveApiTestSupport {

    protected static final String VISITOR_TOKEN = "visitor_" + UUID.randomUUID();
    protected static final Instant URL_EXPIRES_AT = Instant.parse("2030-01-01T00:00:00Z");

    @Autowired
    protected WebApplicationContext context;
    @Autowired
    protected JdbcTemplate jdbc;
    @MockitoBean
    protected JwtDecoder jwtDecoder;
    @MockitoBean
    protected MemberSessionValidator memberSessionValidator;
    @MockitoBean
    protected VisitorSessionValidator visitorSessionValidator;
    @MockitoBean
    protected ArchiveImageStorage storage;

    protected MockMvc mockMvc;
    protected ArchiveRows rows;
    protected long memberId;
    protected long otherMemberId;

    @BeforeEach
    void setUpApi() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
        rows = new ArchiveRows(jdbc);
        memberId = ArchiveRows.newMemberId();
        otherMemberId = ArchiveRows.newMemberId();
        when(memberSessionValidator.isActive(any())).thenReturn(true);
        when(visitorSessionValidator.isActive(VISITOR_TOKEN)).thenReturn(true);
        when(visitorSessionValidator.authenticate(VISITOR_TOKEN))
                .thenReturn(Optional.of(new AuthenticatedVisitor(UUID.randomUUID())));
        when(storage.createViewUrl(anyString()))
                .thenAnswer(invocation -> new PresignedUrl("https://s3.test/" + invocation.getArgument(0),
                        URL_EXPIRES_AT));
    }

    @AfterEach
    void tearDownApi() {
        rows.deleteAll(memberId);
        rows.deleteAll(otherMemberId);
    }

    protected String bearer(final long id) {
        final String token = "member-" + id;
        when(jwtDecoder.decode(token)).thenReturn(Jwt.withTokenValue(token)
                .header("alg", "RS256")
                .subject(String.valueOf(id))
                .claim("sid", UUID.randomUUID().toString())
                .build());
        return "Bearer " + token;
    }

    protected static String visitorBearer() {
        return "Bearer " + VISITOR_TOKEN;
    }
}
