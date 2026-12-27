package framey.archive.application.service;

import java.util.Set;

import framey.archive.application.dto.ImageFile;
import framey.archive.domain.exception.ArchiveErrorCode;
import framey.web.exception.BusinessException;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * 형식과 크기 상한은 iOS와 합의 전 가정이다(JPEG·PNG, 이미지 10MB, 썸네일 1MB).
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ArchiveImageRules {

    private static final Set<String> ALLOWED_TYPES = Set.of("image/jpeg", "image/png");

    static void validate(final ImageFile image, final ImageFile thumbnail) {
        validate(image, 10L * 1024 * 1024);
        validate(thumbnail, 1024L * 1024);
    }

    private static void validate(final ImageFile file, final long maxLength) {
        if (file == null
                || file.contentType() == null
                || !ALLOWED_TYPES.contains(file.contentType())
                || file.contentLength() <= 0
                || file.contentLength() > maxLength) {
            throw new BusinessException(ArchiveErrorCode.INVALID_IMAGE);
        }
    }
}
