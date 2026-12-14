package framey.web.exception;

import framey.web.response.ErrorCode;
import lombok.Getter;

@Getter
public class InvalidStateException extends IllegalStateException {

    private final ErrorCode errorCode;

    public InvalidStateException(final ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }

    public InvalidStateException(
            final ErrorCode errorCode,
            final String message
    ) {
        super(message);
        this.errorCode = errorCode;
    }

    public InvalidStateException(
            final ErrorCode errorCode,
            final Throwable cause
    ) {
        super(errorCode.getMessage(), cause);
        this.errorCode = errorCode;
    }
}
