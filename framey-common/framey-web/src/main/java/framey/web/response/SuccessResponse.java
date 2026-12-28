package framey.web.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder(access = AccessLevel.PRIVATE)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class SuccessResponse<T> {

    private final T data;
    private final String message;

    // 데이터만 반환하는 경우
    public static <T> SuccessResponse<T> of(final T data) {
        return of(data, null);
    }

    // 데이터와 메시지를 함께 반환하는 경우
    public static <T> SuccessResponse<T> of(final T data, final String message) {
        return SuccessResponse.<T>builder()
                .data(data)
                .message(message)
                .build();
    }

    // 메시지만 반환하는 경우
    public static SuccessResponse<Void> of(final String message) {
        return of(null, message);
    }
}
