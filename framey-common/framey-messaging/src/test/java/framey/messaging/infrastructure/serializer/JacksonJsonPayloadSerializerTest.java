package framey.messaging.infrastructure.serializer;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.core.JacksonException;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JacksonJsonPayloadSerializerTest {

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final JacksonJsonPayloadSerializer serializer = new JacksonJsonPayloadSerializer(mapper);

    @DisplayName("페이로드를 별도 감싸기 없이 JSON으로 직렬화한다")
    @Test
    void serializesPayloadWithoutEnvelope() {
        final var payload = Map.of(
                "schemaVersion",
                1,
                "name",
                "테스트"
        );

        assertThat(mapper.readTree(serializer.serialize(payload)))
                .isEqualTo(mapper.valueToTree(payload));
    }

    @DisplayName("Jackson 직렬화 실패 예외를 그대로 전파한다")
    @Test
    void propagatesJacksonFailure() {
        assertThatThrownBy(() -> serializer.serialize(new FailingPayload()))
                .isInstanceOf(JacksonException.class)
                .hasRootCauseInstanceOf(IllegalStateException.class);
    }

    @DisplayName("null 페이로드는 직렬화할 수 없다")
    @Test
    void rejectsNullPayload() {
        assertThatThrownBy(() -> serializer.serialize(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("메시지 페이로드는 null일 수 없습니다.");
    }

    public static class FailingPayload {

        public String getValue() {
            throw new IllegalStateException("serialization failed");
        }
    }
}
