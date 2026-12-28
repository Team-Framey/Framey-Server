package framey.collage;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Optional;
import java.util.UUID;

import jakarta.servlet.Filter;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import framey.security.application.port.out.session.VisitorSessionValidator;
import framey.security.domain.model.AuthenticatedVisitor;


@SpringBootTest
@ActiveProfiles("test")
class CollageAccessIntegrationTest {

    @Autowired
    private WebApplicationContext context;
    @MockitoBean
    private VisitorSessionValidator visitorSessionValidator;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
    }

    @Test
    @DisplayName("토큰 없이 콜라주 API를 호출하면 401로 거부한다")
    void rejectsAnonymous() throws Exception {
        mockMvc.perform(get("/api/v1/collages/probe")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("발급된 비회원 토큰은 콜라주 API 인증을 통과한다")
    void acceptsVisitor() throws Exception {
        final String token = "visitor_" + UUID.randomUUID();
        when(visitorSessionValidator.authenticate(token))
                .thenReturn(Optional.of(new AuthenticatedVisitor(UUID.randomUUID())));

        mockMvc.perform(get("/api/v1/collages/probe").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("저장되지 않은 비회원 토큰은 401로 거부한다")
    void rejectsUnknownVisitor() throws Exception {
        mockMvc.perform(get("/api/v1/collages/probe").header(HttpHeaders.AUTHORIZATION, "Bearer visitor_unknown"))
                .andExpect(status().isUnauthorized());
    }
}
