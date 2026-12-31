package framey.member.presentation.internal.controller;

import framey.member.application.service.session.VisitorSessionService;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InternalVisitorSessionControllerTest {

    private final VisitorSessionService service = mock(VisitorSessionService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new InternalVisitorSessionController(service)).build();

    @Test
    @DisplayName("내부 상태 조회도 Bearer의 대소문자와 여러 칸의 공백을 허용한다")
    void acceptsBearerScheme() throws Exception {
        when(service.isActive("visitor_token")).thenReturn(true);

        mvc.perform(get("/api/v1/visitor/internal/session/status")
                        .header(HttpHeaders.AUTHORIZATION, "bearer   visitor_token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.active").value(true));
    }

    @Test
    @DisplayName("인증 헤더가 중복되면 세션을 연장하지 않는다")
    void rejectsDuplicateHeaders() throws Exception {
        mvc.perform(post("/api/v1/visitor/internal/verify")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer visitor_one", "Bearer visitor_two"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.active").value(false));
        verifyNoInteractions(service);
    }
}
