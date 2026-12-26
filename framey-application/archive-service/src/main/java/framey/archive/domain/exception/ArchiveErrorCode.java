package framey.archive.domain.exception;

import framey.web.response.ErrorCode;
import framey.web.response.ErrorType;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
@Getter
public enum ArchiveErrorCode implements ErrorCode {

    ARCHIVE_NOT_FOUND("ARCHIVE-001", "보관함 항목을 찾을 수 없습니다.", ErrorType.NOT_FOUND);

    private final String value;
    private final String message;
    private final ErrorType type;
}
