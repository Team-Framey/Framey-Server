package framey.monitoring.filter;

import jakarta.servlet.FilterChain;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TraceIdFilterTest {

    private final TraceIdFilter filter = new TraceIdFilter();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    @DisplayName("traceId 헤더가 없으면 16자리 traceId를 생성해 MDC와 응답 헤더에 싣는다")
    void generatesTraceId() throws Exception {
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final AtomicReference<String> inChain = new AtomicReference<>();

        filter.doFilter(new MockHttpServletRequest(), response, captureMdc(inChain));

        assertThat(inChain.get()).matches("[0-9a-f]{16}");
        assertThat(response.getHeader(TraceIdFilter.TRACE_ID_HEADER)).isEqualTo(inChain.get());
    }

    @Test
    @DisplayName("유효한 X-Trace-Id 헤더는 그대로 이어받는다")
    void reusesValidIncomingTraceId() throws Exception {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TraceIdFilter.TRACE_ID_HEADER, "gateway-trace_01");
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final AtomicReference<String> inChain = new AtomicReference<>();

        filter.doFilter(request, response, captureMdc(inChain));

        assertThat(inChain.get()).isEqualTo("gateway-trace_01");
        assertThat(response.getHeader(TraceIdFilter.TRACE_ID_HEADER)).isEqualTo("gateway-trace_01");
    }

    @Test
    @DisplayName("형식이 잘못된 헤더(로그 인젝션 등)는 버리고 새로 생성한다")
    void replacesInvalidIncomingTraceId() throws Exception {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TraceIdFilter.TRACE_ID_HEADER, "abc\nINFO forged log line");
        final AtomicReference<String> inChain = new AtomicReference<>();

        filter.doFilter(request, new MockHttpServletResponse(), captureMdc(inChain));

        assertThat(inChain.get()).matches("[0-9a-f]{16}");
    }

    @Test
    @DisplayName("요청이 끝나거나 예외가 나도 MDC의 traceId는 제거된다")
    void clearsMdcAfterRequest() throws Exception {
        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), (req, res) -> {
        });

        assertThat(MDC.get(TraceIdFilter.TRACE_ID)).isNull();

        final FilterChain failing = (req, res) -> {
            throw new IllegalStateException("boom");
        };

        assertThatThrownBy(() ->
                filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), failing))
                .isInstanceOf(IllegalStateException.class);

        assertThat(MDC.get(TraceIdFilter.TRACE_ID)).isNull();
    }

    @DisplayName("허용되지 않는 TraceId 헤더는 새 값으로 대체하고 다른 MDC 값은 유지한다")
    @ParameterizedTest
    @ValueSource(strings = {"", " ", "contains space", "abc\r\nforged", "한글", "a/b", "a.b", "a\tb"})
    void replacesInvalidHeaderBoundaries(final String incoming) throws Exception {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TraceIdFilter.TRACE_ID_HEADER, incoming);
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final AtomicReference<String> inChain = new AtomicReference<>();
        MDC.put("other", "preserved");

        filter.doFilter(request, response, captureMdc(inChain));

        assertThat(inChain.get()).matches("[0-9a-f]{16}");
        assertThat(response.getHeader(TraceIdFilter.TRACE_ID_HEADER)).isEqualTo(inChain.get());
        assertThat(MDC.get("traceId")).isNull();
        assertThat(MDC.get("other")).isEqualTo("preserved");
    }

    @DisplayName("TraceId 헤더는 1자부터 64자까지만 허용한다")
    @ParameterizedTest
    @ValueSource(ints = {1, 64, 65, 1024})
    void enforcesHeaderLengthBoundaries(final int length) throws Exception {
        final String incoming = "a".repeat(length);
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TraceIdFilter.TRACE_ID_HEADER, incoming);
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final AtomicReference<String> inChain = new AtomicReference<>();

        filter.doFilter(request, response, captureMdc(inChain));

        if (length <= 64) {
            assertThat(inChain.get()).isEqualTo(incoming);
        } else {
            assertThat(inChain.get()).matches("[0-9a-f]{16}");
        }
        assertThat(response.getHeader(TraceIdFilter.TRACE_ID_HEADER)).isEqualTo(inChain.get());
        assertThat(MDC.get("traceId")).isNull();
    }

    private FilterChain captureMdc(final AtomicReference<String> holder) {
        return (req, res) -> holder.set(MDC.get(TraceIdFilter.TRACE_ID));
    }
}
