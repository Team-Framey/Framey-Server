package framey.security.domain.model;

import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;
import java.util.UUID;


public record AuthenticatedVisitor(UUID visitorId) implements AuthPrincipal {

    public AuthenticatedVisitor {
        if (visitorId == null) {
            throw new BusinessException(CommonErrorCode.AUTHENTICATION_REQUIRED);
        }
    }
}
