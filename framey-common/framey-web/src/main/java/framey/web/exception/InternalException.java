package framey.web.exception;

import framey.web.response.ErrorCode;
import lombok.Getter;

@Getter
public class InternalException extends RuntimeException {

    private final ErrorCode errorCode;

    public InternalException(final ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }

    public InternalException(
            final ErrorCode errorCode,
            final Throwable cause
    ) {
        super(errorCode.getMessage(), cause);
        this.errorCode = errorCode;
    }
}
