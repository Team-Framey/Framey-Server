package framey.security.infrastructure.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import framey.security.domain.model.AuthenticatedVisitor;
import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;

class HttpVisitorSessionValidatorTest {

    private static final String STATUS_URL = "http://member/internal/v1/visitor-session";
    private static final String VERIFY_URL = "http://member/internal/v1/visitor-sessions/verify";

    private final RestClient.Builder builder = RestClient.builder().baseUrl("http://member");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final HttpVisitorSessionValidator validator = new HttpVisitorSessionValidator(builder.build());

    @Test
    @DisplayName("상태 확인은 비회원 토큰을 Bearer로 전달하고 active 값을 반환한다")
    void checksStatus() {
        server.expect(requestTo(STATUS_URL))
                .andExpect(header("Authorization", "Bearer visitor_token"))
                .andRespond(withSuccess(body("{\"active\":true}"), MediaType.APPLICATION_JSON));

        assertThat(validator.isActive("visitor_token")).isTrue();
    }

    @Test
    @DisplayName("검증에 성공하면 비회원 식별자를 반환한다")
    void authenticatesVisitor() {
        final UUID visitorId = UUID.randomUUID();
        server.expect(requestTo(VERIFY_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer visitor_token"))
                .andRespond(withSuccess(body("{\"active\":true,\"visitorId\":\"" + visitorId + "\"}"),
                        MediaType.APPLICATION_JSON));

        assertThat(validator.authenticate("visitor_token")).contains(new AuthenticatedVisitor(visitorId));
    }

    @Test
    @DisplayName("비활성 세션이면 빈 결과를 반환한다")
    void rejectsInactiveVisitor() {
        server.expect(requestTo(VERIFY_URL)).andRespond(
                withSuccess(body("{\"active\":false,\"visitorId\":null}"), MediaType.APPLICATION_JSON));

        assertThat(validator.authenticate("visitor_token")).isEmpty();
    }

    @Test
    @DisplayName("활성인데 식별자가 없는 응답은 서비스 이용 불가로 처리한다")
    void incompleteResponseIsUnavailable() {
        server.expect(requestTo(VERIFY_URL))
                .andRespond(withSuccess(body("{\"active\":true}"), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> validator.authenticate("visitor_token"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", CommonErrorCode.SERVICE_UNAVAILABLE);
    }

    private String body(final String data) {
        return "{\"code\":\"SC-001\",\"message\":\"ok\",\"data\":" + data + "}";
    }
}
