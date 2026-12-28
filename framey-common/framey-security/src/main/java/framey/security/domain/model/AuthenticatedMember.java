package framey.security.domain.model;

import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;


import java.util.UUID;

public record AuthenticatedMember(Long memberId, UUID sessionId) implements AuthPrincipal {
    public AuthenticatedMember {
        if (memberId == null || memberId <= 0 || sessionId == null) {
            throw new BusinessException(CommonErrorCode.AUTHENTICATION_REQUIRED);
        }
    }

    public static AuthenticatedMember of(final String subject, final String sid) {
        if (subject == null || subject.isBlank()
                || sid == null || sid.isBlank()) {
            throw new BusinessException(CommonErrorCode.AUTHENTICATION_REQUIRED);
        }

        try {
            final long memberId = Long.parseLong(subject);
            final UUID sessionId = UUID.fromString(sid);

            if (!sessionId.toString().equalsIgnoreCase(sid)) {
                throw new BusinessException(CommonErrorCode.AUTHENTICATION_REQUIRED);
            }

            return new AuthenticatedMember(memberId, sessionId);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(CommonErrorCode.AUTHENTICATION_REQUIRED);
        }
    }
}
