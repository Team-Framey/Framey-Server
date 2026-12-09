package framey.messaging.application.port.out.dto;

public record PublishResult(
        boolean success,
        String error
) {
    public PublishResult {
        if (success && error != null) {
            throw new IllegalArgumentException(
                    "성공한 발행 결과는 오류 메시지를 가질 수 없습니다."
            );
        }

        if (!success && (error == null || error.isBlank())) {
            throw new IllegalArgumentException(
                    "실패한 발행 결과에는 오류 메시지가 필요합니다."
            );
        }
    }

    public static PublishResult succeeded() {
        return new PublishResult(true, null);
    }

    public static PublishResult failed(final String error) {
        return new PublishResult(false, error);
    }
}
