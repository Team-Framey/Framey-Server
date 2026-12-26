package framey.archive.application.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;

class UploadIdTest {

    @Test
    @DisplayName("발급 시각의 epochMilli와 UUID로 업로드 ID를 만든다")
    void issues() {
        final Instant now = Instant.parse("2026-12-27T01:02:03.456789Z");

        final UploadId uploadId = UploadId.issue(now);

        assertThat(uploadId.value())
                .matches("1798333323456-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
        assertThat(uploadId.issuedAt()).isEqualTo(Instant.parse("2026-12-27T01:02:03.456Z"));
    }

    @Test
    @DisplayName("같은 시각에 발급해도 업로드 ID는 서로 다르다")
    void issuesUniqueIds() {
        final Instant now = Instant.parse("2026-12-27T00:00:00Z");

        assertThat(UploadId.issue(now)).isNotEqualTo(UploadId.issue(now));
    }

    @Test
    @DisplayName("문자열을 해석하면 발급 시각과 값을 그대로 되살린다")
    void parses() {
        final UploadId issued = UploadId.issue(Instant.parse("2026-12-27T00:00:00.001Z"));

        final UploadId parsed = UploadId.parse(issued.value());

        assertThat(parsed).isEqualTo(issued);
        assertThat(parsed.issuedAt()).isEqualTo(Instant.parse("2026-12-27T00:00:00.001Z"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "1798333323456",
            "abc-0e8f3b2a-6a2b-4b8e-9a51-6b5e9b1f2c3d",
            "-0e8f3b2a-6a2b-4b8e-9a51-6b5e9b1f2c3d",
            "-1-0e8f3b2a-6a2b-4b8e-9a51-6b5e9b1f2c3d",
            "1798333323456-not-a-uuid",
            "1798333323456-0E8F3B2A-6A2B-4B8E-9A51-6B5E9B1F2C3D",
            "1798333323456-0e8f3b2a-6a2b-4b8e-9a51-6b5e9b1f2c3d/../x",
            "99999999999999999999-0e8f3b2a-6a2b-4b8e-9a51-6b5e9b1f2c3d"
    })
    @DisplayName("형식이 다른 업로드 ID는 400 CM-005로 거부한다")
    void rejectsInvalidFormat(final String value) {
        assertThatThrownBy(() -> UploadId.parse(value))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_REQUEST_PARAMETER));
    }
}
