package framey.member.presentation.internal.dto.response;

import framey.security.domain.model.AuthenticatedVisitor;

import org.jspecify.annotations.Nullable;

import java.util.UUID;

public record VisitorSessionVerificationResponse(
        boolean active,
        @Nullable UUID visitorId
) {
    public static VisitorSessionVerificationResponse from(final @Nullable AuthenticatedVisitor visitor) {
        return new VisitorSessionVerificationResponse(
                visitor != null,
                visitor != null ? visitor.visitorId() : null
        );
    }
}
