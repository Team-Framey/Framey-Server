package framey.web.advice;

import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;
import framey.web.exception.TooManyRequestsException;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validation;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class CommonExceptionHandlerHttpTest {

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new Controller())
                .setControllerAdvice(new CommonExceptionHandler())
                .build();
    }

    @DisplayName("지원하지 않는 HTTP 메서드는 405와 CM-002 및 Allow 헤더로 응답한다")
    @Test
    void unsupportedMethodReturns405AndAllowHeader() throws Exception {
        mvc.perform(post("/probe"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", "GET"))
                .andExpect(jsonPath("$.code").value("CM-002"))
                .andExpect(jsonPath("$.message").value("지원하지 않는 HTTP 메서드입니다."));
    }

    @DisplayName("인증이 필요하면 401과 CM-006으로 응답한다")
    @Test
    void authenticationFailureReturns401() throws Exception {
        mvc.perform(get("/probe"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("CM-006"))
                .andExpect(jsonPath("$.message").value("인증이 필요합니다."))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.errors").doesNotExist());
    }

    @DisplayName("잘못되거나 누락된 JSON 본문은 400과 CM-005로 응답한다")
    @Test
    void malformedAndMissingJsonReturn400() throws Exception {
        for (String body : new String[]{"{", ""}) {
            mvc.perform(post("/body").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("CM-005"));
        }
    }

    @DisplayName("누락되거나 잘못된 요청 파라미터는 400과 CM-005로 응답한다")
    @Test
    void missingAndInvalidParametersReturn400() throws Exception {
        for (String value : new String[]{"", "not-a-number", "0"}) {
            mvc.perform(get("/parameter").param("id", value))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("CM-005"));
        }
        mvc.perform(get("/parameter"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CM-005"));
    }

    @DisplayName("본문 검증 실패는 필드별 사유를 함께 응답한다")
    @Test
    void invalidBodyReturnsFieldErrors() throws Exception {
        for (String path : new String[]{"/valid-body", "/valid-body-and-parameter?id=1", "/service-input"}) {
            mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("CM-005"))
                    .andExpect(jsonPath("$.errors.length()").value(1))
                    .andExpect(jsonPath("$.errors[0].field").value("name"))
                    .andExpect(jsonPath("$.errors[0].reason").value("이름은 필수입니다."));
        }
    }

    @DisplayName("파라미터 제약 위반은 파라미터 이름과 사유를 함께 응답한다")
    @Test
    void invalidParameterReturnsFieldError() throws Exception {
        mvc.perform(get("/parameter").param("id", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("id"))
                .andExpect(jsonPath("$.errors[0].reason").value("1 이상이어야 합니다."));
    }

    @DisplayName("바인딩 타입 오류는 내부 타입 정보를 노출하지 않는다")
    @Test
    void bindingFailureHidesInternalType() throws Exception {
        mvc.perform(get("/query").param("id", "not-a-number"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("id"))
                .andExpect(jsonPath("$.errors[0].reason")
                        .value(CommonErrorCode.INVALID_REQUEST_PARAMETER.getMessage()));
    }

    @DisplayName("필수 헤더가 없으면 400과 CM-005로 응답한다")
    @Test
    void missingHeaderReturns400() throws Exception {
        mvc.perform(get("/header"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CM-005"));
    }

    @DisplayName("컨트롤러 반환값 검증 실패는 500과 CM-003으로 응답한다")
    @Test
    void returnValueValidationFailureReturns500() throws Exception {
        mvc.perform(get("/invalid-return"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("CM-003"));
    }

    @DisplayName("내부 오류는 상세 정보를 노출하지 않고 500과 CM-003으로 응답한다")
    @Test
    void internalErrorsDoNotExposePrivateDetails() throws Exception {
        mvc.perform(get("/internal"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("CM-003"))
                .andExpect(jsonPath("$.message").value("서버 내부 오류가 발생했습니다."));
    }

    @DisplayName("지원하지 않는 Content-Type은 415와 CM-001 및 지원 타입 헤더로 응답한다")
    @Test
    void unsupportedContentTypeReturns415() throws Exception {
        mvc.perform(post("/body").contentType(MediaType.TEXT_PLAIN).content("payload"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(header().string("Accept", MediaType.APPLICATION_JSON_VALUE))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(415))
                .andExpect(jsonPath("$.code").value("CM-001"));
    }

    @DisplayName("지원하지 않는 Accept는 406과 CM-001 JSON 응답을 반환한다")
    @Test
    void unsupportedAcceptReturns406() throws Exception {
        mvc.perform(get("/json").accept(MediaType.APPLICATION_XML))
                .andExpect(status().isNotAcceptable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("CM-001"));
    }

    @DisplayName("요청 횟수를 넘으면 429와 Retry-After 헤더로 응답한다")
    @Test
    void tooManyRequestsReturns429AndRetryAfter() throws Exception {
        mvc.perform(get("/too-many"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "7"))
                .andExpect(jsonPath("$.code").value("CM-008"));
    }

    @RestController
    static class Controller {

        @PostMapping(value = "/body", consumes = MediaType.APPLICATION_JSON_VALUE)
        public void body(@RequestBody final Payload payload) {
        }

        @GetMapping("/parameter")
        public void parameter(@RequestParam("id") @Min(value = 1, message = "1 이상이어야 합니다.") final long id) {
        }

        @PostMapping("/valid-body")
        public void validBody(@Valid @RequestBody final Named body) {
        }

        @PostMapping("/valid-body-and-parameter")
        public void validBodyAndParameter(@Valid @RequestBody final Named body,
                                          @RequestParam("id") @Min(1) final long id) {
        }

        @PostMapping("/service-input")
        public void serviceInput(@RequestBody final Named body) {
            try (var factory = Validation.buildDefaultValidatorFactory()) {
                throw new ConstraintViolationException(factory.getValidator().validate(new Command(body)));
            }
        }

        @GetMapping("/query")
        public void query(@ModelAttribute final Payload query) {
        }

        @GetMapping("/header")
        public void header(@RequestHeader("X-Probe") final String value) {
        }

        @GetMapping("/invalid-return")
        @Min(1)
        public int invalidReturn() {
            return 0;
        }

        @GetMapping("/internal")
        public void internal() {
            throw new IllegalStateException("private database password");
        }

        @GetMapping(value = "/json", produces = MediaType.APPLICATION_JSON_VALUE)
        public Payload json() {
            return new Payload(1L);
        }

        @GetMapping("/too-many")
        public void tooMany() {
            throw new TooManyRequestsException(CommonErrorCode.TOO_MANY_REQUESTS, 7);
        }

        @GetMapping("/probe")
        public void probe() {
            throw new BusinessException(CommonErrorCode.AUTHENTICATION_REQUIRED);
        }
    }

    record Payload(long id) {
    }

    record Named(@NotBlank(message = "이름은 필수입니다.") String name) {
    }

    record Command(@Valid Named input) {
    }
}
