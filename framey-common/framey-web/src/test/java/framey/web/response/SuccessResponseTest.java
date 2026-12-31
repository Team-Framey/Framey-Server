package framey.web.response;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SuccessResponseTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    @DisplayName("데이터만 담으면 message를 응답하지 않는다")
    void omitsMissingMessage() {
        assertThat(toMap(SuccessResponse.of(1))).isEqualTo(Map.of("data", 1));
    }

    @Test
    @DisplayName("메시지만 담으면 data를 응답하지 않는다")
    void omitsMissingData() {
        assertThat(toMap(SuccessResponse.of("완료되었습니다."))).isEqualTo(Map.of("message", "완료되었습니다."));
    }

    @Test
    @DisplayName("데이터와 메시지를 함께 담는다")
    void containsDataAndMessage() {
        assertThat(toMap(SuccessResponse.of(1, "완료되었습니다.")))
                .isEqualTo(Map.of(
                        "data",
                        1,
                        "message",
                        "완료되었습니다."
                ));
    }

    private Map<?, ?> toMap(final SuccessResponse<?> response) {
        return jsonMapper.readValue(jsonMapper.writeValueAsString(response), Map.class);
    }
}
