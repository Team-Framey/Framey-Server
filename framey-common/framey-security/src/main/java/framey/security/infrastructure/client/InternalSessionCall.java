package framey.security.infrastructure.client;

import java.util.function.Predicate;

import org.slf4j.MDC;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;
import framey.web.response.SuccessCode;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class InternalSessionCall {

    static <T> T execute(
            final RestClient.RequestHeadersSpec<?> request,
            final ParameterizedTypeReference<Payload<T>> type,
            final Predicate<T> complete
    ) {
        try {
            final Payload<T> response = request
                    .headers(InternalSessionCall::propagateTraceId)
                    .retrieve()
                    .body(type);

            if (response == null
                    || !SuccessCode.OK.getValue().equals(response.code())
                    || response.data() == null
                    || !complete.test(response.data())) {
                throw new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE);
            }
            return response.data();
        } catch (RestClientException e) {
            log.warn("세션 확인 요청에 실패했습니다. type={}", e.getClass().getSimpleName());
            throw new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE);
        }
    }

    private static void propagateTraceId(final HttpHeaders headers) {
        final String traceId = MDC.get("traceId");

        if (traceId != null) {
            headers.set("X-Trace-Id", traceId);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Payload<T>(String code, T data) {
    }
}
