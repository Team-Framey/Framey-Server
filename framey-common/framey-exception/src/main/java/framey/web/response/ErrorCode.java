package framey.web.response;

public interface ErrorCode {
    String getValue();

    String getMessage();

    ErrorType getType();
}
