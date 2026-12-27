package framey.archive.application.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;

class ArchiveCursorTest {

    @Test
    @DisplayName("커서를 문자열로 바꾸고 다시 읽으면 같은 값이 된다")
    void roundTrips() {
        final ArchiveCursor cursor = new ArchiveCursor(Instant.parse("2026-12-27T01:02:03.123456Z"), 42L);

        assertThat(ArchiveCursor.decode(cursor.encode())).isEqualTo(cursor);
    }

    @Test
    @DisplayName("저장 시각의 마이크로초까지 보존한다")
    void keepsMicroseconds() {
        final Instant savedAt = Instant.parse("2026-12-27T01:02:03.000001Z");

        final ArchiveCursor decoded = ArchiveCursor.decode(new ArchiveCursor(savedAt, 7L).encode());

        assertThat(decoded.savedAt()).isEqualTo(savedAt);
    }

    @Test
    @DisplayName("저장 시각이 될 수 없는 1970년 이전 시각은 400 CM-005로 거부한다")
    void rejectsTimeBeforeEpoch() {
        final String value = new ArchiveCursor(Instant.parse("1969-12-31T23:59:59.999999Z"), 1L).encode();

        assertThatThrownBy(() -> ArchiveCursor.decode(value))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_REQUEST_PARAMETER));
    }

    @Test
    @DisplayName("커서 문자열은 URL에 그대로 넣을 수 있는 문자만 쓴다")
    void encodesUrlSafe() {
        final String encoded = new ArchiveCursor(Instant.parse("2026-12-27T01:02:03.999999Z"), Long.MAX_VALUE)
                .encode();

        assertThat(encoded).matches("[A-Za-z0-9_-]+");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "not-base64!", "@@@", "MTIz", "YWJjOjE", "MTIzOmFiYw", "MTIzOjA", "MTIzOi0x",
            "MTIzOjE6Mg"})
    @DisplayName("해석할 수 없는 커서는 400 CM-005로 거부한다")
    void rejectsBrokenCursor(final String value) {
        assertThatThrownBy(() -> ArchiveCursor.decode(value))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_REQUEST_PARAMETER));
    }

    @Test
    @DisplayName("long 범위를 넘는 시각 값은 400 CM-005로 거부한다")
    void rejectsOverflowingTime() {
        final String value = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(("99999999999999999999:1").getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> ArchiveCursor.decode(value))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_REQUEST_PARAMETER));
    }
}
