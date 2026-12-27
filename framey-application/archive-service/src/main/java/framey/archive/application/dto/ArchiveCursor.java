package framey.archive.application.dto;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;

import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;

/**
 * 목록의 다음 페이지 위치. PostgreSQL 시각 정밀도가 마이크로초라 밀리초로 줄이면 항목이 빠지거나 겹친다.
 */
public record ArchiveCursor(Instant savedAt, Long archiveId) {

    private static final String SEPARATOR = ":";

    public String encode() {
        final long micros = ChronoUnit.MICROS.between(Instant.EPOCH, savedAt);
        final String raw = micros + SEPARATOR + archiveId;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public static ArchiveCursor decode(final String value) {
        try {
            final String raw = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
            final String[] parts = raw.split(SEPARATOR, -1);
            if (parts.length != 2) {
                throw invalid();
            }
            final long micros = Long.parseLong(parts[0]);
            final long archiveId = Long.parseLong(parts[1]);
            if (micros < 0 || archiveId <= 0) {
                throw invalid();
            }
            return new ArchiveCursor(Instant.EPOCH.plus(micros, ChronoUnit.MICROS), archiveId);
        } catch (IllegalArgumentException | ArithmeticException e) {
            throw invalid();
        }
    }

    private static BusinessException invalid() {
        return new BusinessException(CommonErrorCode.INVALID_REQUEST_PARAMETER, "해석할 수 없는 보관함 커서");
    }
}
