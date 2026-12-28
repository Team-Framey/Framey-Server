package framey.web.exception;

import framey.web.response.ErrorCode;
import lombok.Getter;

@Getter
public class TooManyRequestsException extends BusinessException {

    private final long retryAfterSeconds;

    public TooManyRequestsException(final ErrorCode errorCode, final long retryAfterSeconds) {
        super(errorCode);
        this.retryAfterSeconds = retryAfterSeconds;
    }
}
