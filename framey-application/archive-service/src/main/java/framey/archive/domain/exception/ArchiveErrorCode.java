package framey.archive.domain.exception;

import framey.web.response.ErrorCode;
import framey.web.response.ErrorType;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
@Getter
public enum ArchiveErrorCode implements ErrorCode {

    ARCHIVE_NOT_FOUND("ARCHIVE-001", "보관함 항목을 찾을 수 없습니다.", ErrorType.NOT_FOUND),
    ARCHIVE_FULL("ARCHIVE-002", "보관함이 가득 찼습니다. 항목을 삭제한 뒤 다시 저장해 주세요.", ErrorType.CONFLICT),
    UPLOADED_IMAGE_NOT_FOUND("ARCHIVE-003", "업로드된 이미지를 찾을 수 없습니다.", ErrorType.BAD_REQUEST),
    INVALID_IMAGE("ARCHIVE-004", "이미지 형식이나 크기가 올바르지 않습니다.", ErrorType.BAD_REQUEST),
    ARCHIVE_SAVE_CONFLICT("ARCHIVE-005", "저장 요청이 동시에 몰려 처리하지 못했습니다. 다시 시도해 주세요.", ErrorType.CONFLICT),
    RECORDED_ARCHIVE_MISSING("ARCHIVE-006", "저장한 보관함 항목을 다시 읽지 못했습니다.", ErrorType.INTERNAL_SERVER_ERROR);

    private final String value;
    private final String message;
    private final ErrorType type;
}
