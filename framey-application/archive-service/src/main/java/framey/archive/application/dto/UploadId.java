package framey.archive.application.dto;

import java.time.Instant;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;

/**
 * {발급 시각 epochMilli}-{UUID}. 발급 시각은 같은 작업의 저장 순서를 정하는 데 쓰이며 저장된 savedAt이 된다.
 */
public record UploadId(Instant issuedAt, UUID nonce) {

    private static final Pattern FORMAT = Pattern.compile(
            "(\\d{1,18})-([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})");

    public static UploadId issue(final Instant now) {
        return new UploadId(Instant.ofEpochMilli(now.toEpochMilli()), UUID.randomUUID());
    }

    public static UploadId parse(final String value) {
        final Matcher matcher = value == null ? null : FORMAT.matcher(value);
        if (matcher == null || !matcher.matches()) {
            throw new BusinessException(CommonErrorCode.INVALID_REQUEST_PARAMETER, "형식이 다른 업로드 ID");
        }
        return new UploadId(Instant.ofEpochMilli(Long.parseLong(matcher.group(1))),
                UUID.fromString(matcher.group(2)));
    }

    public String value() {
        return issuedAt.toEpochMilli() + "-" + nonce;
    }
}
