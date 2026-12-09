package framey.messaging.application.port.out;

public record PublishResult(
        boolean success,
        String error
) {
    public static PublishResult succeeded() {
        return new PublishResult(
                true,
                null
        );
    }

    public static PublishResult failed(String error) {
        return new PublishResult(
                false,
                error
        );
    }
}
