package framey.member.domain.model.session;

import framey.member.domain.exception.MemberErrorCode;
import lombok.Getter;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Getter
public final class UsedRefreshToken {

    private final UUID sessionId;
    private final byte[] tokenHash;
    private final UUID requestId;
    private final Instant usedAt;
    private final byte[] successorHash;
    private final String encryptedResponse;
    private final Instant retryUntil;

    private UsedRefreshToken(
            final UUID sessionId,
            final byte[] tokenHash,
            final UUID requestId,
            final Instant usedAt,
            final byte[] successorHash,
            final String encryptedResponse,
            final Instant retryUntil
    ) {
        validateRetryWindow(usedAt, retryUntil);

        this.sessionId = Objects.requireNonNull(sessionId);
        this.tokenHash = tokenHash.clone();
        this.requestId = Objects.requireNonNull(requestId);
        this.usedAt = usedAt;
        this.successorHash = successorHash.clone();
        this.encryptedResponse = encryptedResponse;
        this.retryUntil = retryUntil;
    }

    public static UsedRefreshToken create(
            final UUID sessionId,
            final byte[] tokenHash,
            final UUID requestId,
            final Instant usedAt,
            final byte[] successorHash,
            final String encryptedResponse,
            final Duration retryWindow
    ) {
        validateEncryptedResponse(encryptedResponse);

        return new UsedRefreshToken(
                sessionId,
                tokenHash,
                requestId,
                usedAt,
                successorHash,
                encryptedResponse,
                usedAt.plus(retryWindow)
        );
    }

    // 저장된 이력 복원, 응답이 정리된 이력 포함
    public static UsedRefreshToken restore(
            final UUID sessionId,
            final byte[] tokenHash,
            final UUID requestId,
            final Instant usedAt,
            final byte[] successorHash,
            final String encryptedResponse,
            final Instant retryUntil
    ) {
        return new UsedRefreshToken(
                sessionId,
                tokenHash,
                requestId,
                usedAt,
                successorHash,
                encryptedResponse,
                retryUntil
        );
    }

    // 같은 요청 ID와 재시도 허용 시간 확인
    public boolean isRetryable(final UUID candidateRequestId, final Instant now) {
        return encryptedResponse != null
                && requestId.equals(candidateRequestId)
                && !now.isBefore(usedAt)
                && now.isBefore(retryUntil);
    }

    public byte[] getTokenHash() {
        return tokenHash.clone();
    }

    public byte[] getSuccessorHash() {
        return successorHash.clone();
    }

    private static void validateRetryWindow(final Instant usedAt, final Instant retryUntil) {
        if (!retryUntil.isAfter(usedAt)) {
            throw new IllegalStateException(MemberErrorCode.INVALID_REISSUE_RETRY_WINDOW.getMessage());
        }
    }

    private static void validateEncryptedResponse(final String encryptedResponse) {
        if (encryptedResponse == null || encryptedResponse.isBlank()) {
            throw new IllegalStateException(MemberErrorCode.REISSUE_RESPONSE_REQUIRED.getMessage());
        }
    }
}
