package framey.security.infrastructure.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import framey.security.domain.model.AuthenticatedMember;
import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;

class HttpMemberSessionValidatorTest {

    private static final AuthenticatedMember MEMBER =
            new AuthenticatedMember(7L, UUID.fromString("550e8400-e29b-41d4-a716-446655440000"));
    private static final String URL =
            "http://member/api/v1/member/internal/550e8400-e29b-41d4-a716-446655440000?memberId=7";

    private final RestClient.Builder builder = RestClient.builder().baseUrl("http://member");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final HttpMemberSessionValidator validator = new HttpMemberSessionValidator(builder.build());

    @Test
    @DisplayName("member-service 응답의 active 값을 그대로 반환한다")
    void returnsActiveFlag() {
        server.expect(requestTo(URL)).andRespond(withSuccess(body(true), MediaType.APPLICATION_JSON));
        server.expect(requestTo(URL)).andRespond(withSuccess(body(false), MediaType.APPLICATION_JSON));

        assertThat(validator.isActive(MEMBER)).isTrue();
        assertThat(validator.isActive(MEMBER)).isFalse();
    }

    @Test
    @DisplayName("member-service 호출이 실패하면 서비스 이용 불가 예외를 던진다")
    void failsClosed() {
        server.expect(requestTo(URL)).andRespond(withServerError());

        assertThatThrownBy(() -> validator.isActive(MEMBER))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", CommonErrorCode.SERVICE_UNAVAILABLE);
    }

    @Test
    void incompleteResponseDoesNotLogOutMember() {
        server.expect(requestTo(URL)).andRespond(withSuccess("{\"data\":{}}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> validator.isActive(MEMBER))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", CommonErrorCode.SERVICE_UNAVAILABLE);
    }

    @Test
    @DisplayName("오류 응답 본문이 200으로 와도 서비스 이용 불가로 처리한다")
    void rejectsErrorBody() {
        final String response = "{\"status\":503,\"code\":\"CM-007\",\"message\":\"unavailable\"}";
        server.expect(requestTo(URL)).andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> validator.isActive(MEMBER))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", CommonErrorCode.SERVICE_UNAVAILABLE);
    }

    private String body(final boolean active) {
        return """
                {"data":{"active":%s}}
                """.formatted(active);
    }
}
