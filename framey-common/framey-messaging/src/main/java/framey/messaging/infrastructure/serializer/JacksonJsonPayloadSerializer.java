package framey.messaging.infrastructure.serializer;

import framey.messaging.application.port.out.JsonPayloadSerializer;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

import java.util.Objects;

@RequiredArgsConstructor
public class JacksonJsonPayloadSerializer implements JsonPayloadSerializer {

    private final ObjectMapper objectMapper;

    @Override
    public String serialize(final Object payload) {
        Objects.requireNonNull(payload, "메시지 페이로드는 null일 수 없습니다.");
        return objectMapper.writeValueAsString(payload);
    }
}
