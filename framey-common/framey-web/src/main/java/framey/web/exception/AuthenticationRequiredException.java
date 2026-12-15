package framey.web.exception;

public class AuthenticationRequiredException extends RuntimeException {

    public AuthenticationRequiredException() {
        super(CommonErrorCode.AUTHENTICATION_REQUIRED.getMessage());
    }
}
