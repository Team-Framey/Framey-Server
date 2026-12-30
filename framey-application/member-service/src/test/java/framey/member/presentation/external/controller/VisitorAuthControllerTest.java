package framey.member.presentation.external.controller;

import framey.member.application.dto.session.IssuedVisitorToken;
import framey.member.application.service.session.VisitorSessionService;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Duration;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class VisitorAuthControllerTest {

    private final VisitorSessionService service = mock(VisitorSessionService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new VisitorAuthController(service)).build();

    @Test
    @DisplayName("발급 제한에는 서버가 확인한 주소를 사용하고 유효 시간은 초로 응답한다")
    void issuesUsingRemoteAddress() throws Exception {
        final IssuedVisitorToken token = new IssuedVisitorToken("visitor_token", Duration.ofMinutes(30));
        when(service.publishVisitorToken("127.0.0.1")).thenReturn(token);

        mvc.perform(post("/api/v1/visitor/auth").header("X-Real-IP", "203.0.113.1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.visitorToken").value(token.value()))
                .andExpect(jsonPath("$.data.visitorTokenExpiresIn").value(1800));
    }
}
