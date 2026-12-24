package framey.web.swagger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.method.HandlerMethod;

import framey.web.exception.CommonErrorCode;
import framey.web.response.ErrorCode;
import framey.web.response.ErrorType;
import framey.web.swagger.annotation.ApiErrorCodeExample;
import framey.web.swagger.annotation.PublicApi;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

class ErrorCodeExampleCustomizerTest {

    private final ErrorCodeExampleCustomizer customizer = new ErrorCodeExampleCustomizer();

    @Test
    @DisplayName("어노테이션이 없으면 응답과 보안 설정을 유지한다")
    void preservesUnannotatedOperation() throws Exception {
        final Operation operation = securedOperation();
        assertThat(customize(operation, new Controller(), "plain")).isSameAs(operation);
        assertThat(operation.getSecurity()).hasSize(1);
        assertThat(operation.getResponses()).isNull();
    }

    @Test
    @DisplayName("메서드 또는 컨트롤러의 공개 API는 보안 요구를 제거한다")
    void clearsPublicSecurity() throws Exception {
        assertThat(customize(securedOperation(), new Controller(), "publicMethod").getSecurity()).isEmpty();
        assertThat(customize(securedOperation(), new PublicController(), "plain").getSecurity()).isEmpty();
    }

    @Test
    @DisplayName("공통 오류의 HTTP 상태별로 예제를 묶고 오류 응답 값을 생성한다")
    void groupsCommonErrors() throws Exception {
        final Operation operation = customize(new Operation(), new Controller(), "common");
        assertThat(operation.getResponses()).containsOnlyKeys("400", "401", "404", "405", "429", "500", "503");
        for (CommonErrorCode code : CommonErrorCode.values()) {
            final String status = switch (code) {
                case NOT_FOUND -> "404";
                case METHOD_NOT_ALLOWED -> "405";
                case AUTHENTICATION_REQUIRED -> "401";
                case INTERNAL_SERVER_ERROR -> "500";
                case SERVICE_UNAVAILABLE -> "503";
                case TOO_MANY_REQUESTS -> "429";
                default -> "400";
            };
            final Object value = operation.getResponses().get(status).getContent().get("application/json")
                    .getExamples().get(code.name() + "_" + code.getValue()).getValue();
            assertThat(value).isInstanceOf(framey.web.response.ApiResponse.class);
            final var body = (framey.web.response.ApiResponse<?>) value;
            assertThat(body.getCode()).isEqualTo(code.getValue());
            assertThat(body.getMessage()).isEqualTo(code.getMessage());
            assertThat(body.getData()).isNull();
        }
    }

    @Test
    @DisplayName("include는 enum 이름으로 필터링하고 기존 응답과 예제를 보존한다")
    void mergesFilteredExamples() throws Exception {
        final MediaType media = new MediaType().addExamples("existing", new Example().value("keep"));
        final ApiResponse response = new ApiResponse().description("existing response")
                .content(new Content().addMediaType("application/json", media));
        final Operation operation = new Operation().responses(new ApiResponses().addApiResponse("400", response));
        customize(operation, new Controller(), "filtered");
        assertThat(operation.getResponses().get("400")).isSameAs(response);
        assertThat(response.getDescription()).isEqualTo("existing response");
        assertThat(media.getExamples()).containsOnlyKeys("existing", "INVALID_REQUEST_CM-001");
    }

    @Test
    @DisplayName("기존 응답에 JSON 콘텐츠가 없으면 추가한다")
    void addsMissingContent() throws Exception {
        for (Content content : new Content[]{null, new Content().addMediaType("text/plain", new MediaType())}) {
            final ApiResponse response = new ApiResponse().content(content);
            final Operation operation = new Operation().responses(new ApiResponses().addApiResponse("400", response));
            customize(operation, new Controller(), "domain");
            assertThat(response.getContent().get("application/json").getExamples())
                    .containsKey("BAD_TEST-001");
        }
    }

    @Test
    @DisplayName("enum이 아닌 ErrorCode 구현은 명확한 오류로 거부한다")
    void rejectsNonEnum() {
        assertThatThrownBy(() -> customize(new Operation(), new Controller(), "invalid"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("enum", NonEnumError.class.getName());
    }

    @DisplayName("도메인 오류 코드를 종류별 상태로 묶고 내부 오류 코드는 숨긴다")
    @Test
    void groupsDomainErrorsByTypeAndHidesInternalCode() throws Exception {
        final Operation operation = customize(new Operation(), new Controller(), "domain");
        assertThat(operation.getResponses()).containsOnlyKeys("400", "409", "500", "503", "401", "403");
        final Map<String, DomainError> expected = Map.of("400", DomainError.BAD, "401", DomainError.LOGIN,
                "403", DomainError.DENIED, "409", DomainError.CONFLICT, "503", DomainError.DOWN);
        expected.forEach((status, code) ->
                assertThat(operation.getResponses().get(status).getContent().get("application/json").getExamples())
                        .containsOnlyKeys(code.name() + "_" + code.getValue()));
        final var internal = operation.getResponses().get("500").getContent().get("application/json").getExamples();
        assertThat(internal).containsOnlyKeys("INTERNAL_SERVER_ERROR_CM-003");
        final var body = (framey.web.response.ApiResponse<?>) internal.get("INTERNAL_SERVER_ERROR_CM-003").getValue();
        assertThat(body.getCode()).isEqualTo("CM-003");
        assertThat(body.getMessage()).isEqualTo(CommonErrorCode.INTERNAL_SERVER_ERROR.getMessage());
    }

    @DisplayName("API 문서 인터페이스에 선언된 오류 응답 정보를 읽는다")
    @Test
    void readsAnnotationsFromDocumentationInterface() throws Exception {
        final Operation operation = customize(new Operation(), new DocumentedController(), "conflict");
        assertThat(operation.getResponses()).containsOnlyKeys("409");
    }

    @DisplayName("여러 내부 오류 코드는 공개 CM-003 예제 하나로 통합하고 기존 예제를 덮어쓰지 않는다")
    @Test
    void deduplicatesInternalExamplesAndPreservesExistingExample() throws Exception {
        final Operation operation = customize(new Operation(), new Controller(), "multipleInternal");
        final var examples = operation.getResponses().get("500").getContent().get("application/json").getExamples();
        assertThat(examples).containsOnlyKeys("INTERNAL_SERVER_ERROR_CM-003");
        final Example existing = examples.get("INTERNAL_SERVER_ERROR_CM-003");
        customize(operation, new Controller(), "multipleInternal");
        assertThat(examples).hasSize(1).containsEntry("INTERNAL_SERVER_ERROR_CM-003", existing);
        assertThat(examples.get("INTERNAL_SERVER_ERROR_CM-003")).isSameAs(existing);
        final var body = (framey.web.response.ApiResponse<?>) existing.getValue();
        assertThat(body.getCode()).isEqualTo("CM-003");
        assertThat(body.getMessage()).isEqualTo(CommonErrorCode.INTERNAL_SERVER_ERROR.getMessage());
    }

    private Operation securedOperation() {
        return new Operation().security(List.of(new SecurityRequirement().addList("bearer")));
    }

    private Operation customize(final Operation operation, final Object controller, final String method)
            throws NoSuchMethodException {
        return customizer.customize(operation, new HandlerMethod(controller, controller.getClass().getMethod(method)));
    }

    static class Controller {
        public void plain() {
        }

        @PublicApi
        public void publicMethod() {
        }

        @ApiErrorCodeExample(CommonErrorCode.class)
        public void common() {
        }

        @ApiErrorCodeExample(value = CommonErrorCode.class, include = "INVALID_REQUEST")
        public void filtered() {
        }

        @ApiErrorCodeExample(DomainError.class)
        public void domain() {
        }

        @ApiErrorCodeExample(value = CommonErrorCode.class, include = "INTERNAL_SERVER_ERROR")
        @ApiErrorCodeExample(value = DomainError.class, include = {"BROKEN", "BROKEN_TOO"})
        public void multipleInternal() {
        }

        @ApiErrorCodeExample(NonEnumError.class)
        public void invalid() {
        }
    }

    interface ApiDocs {
        @ApiErrorCodeExample(value = DomainError.class, include = "CONFLICT")
        void conflict();
    }

    static class DocumentedController implements ApiDocs {
        @Override
        public void conflict() {
        }
    }

    @PublicApi
    static class PublicController {
        public void plain() {
        }
    }

    @Getter
    @RequiredArgsConstructor
    enum DomainError implements ErrorCode {
        BAD("TEST-001", ErrorType.BAD_REQUEST),
        LOGIN("TEST-002", ErrorType.UNAUTHORIZED),
        DENIED("TEST-003", ErrorType.FORBIDDEN),
        CONFLICT("TEST-004", ErrorType.CONFLICT),
        BROKEN("TEST-005", ErrorType.INTERNAL_SERVER_ERROR),
        BROKEN_TOO("TEST-006", ErrorType.INTERNAL_SERVER_ERROR),
        DOWN("TEST-007", ErrorType.SERVICE_UNAVAILABLE);

        private final String value;
        private final ErrorType type;

        @Override
        public String getMessage() {
            return "domain error";
        }
    }

    static class NonEnumError implements ErrorCode {
        @Override
        public String getValue() {
            return "TEST-002";
        }

        @Override
        public String getMessage() {
            return "invalid implementation";
        }

        @Override
        public ErrorType getType() {
            return ErrorType.BAD_REQUEST;
        }
    }
}
