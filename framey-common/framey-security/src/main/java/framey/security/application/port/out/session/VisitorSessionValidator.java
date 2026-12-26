package framey.security.application.port.out.session;

import java.util.Optional;

import framey.security.domain.model.AuthenticatedVisitor;

public interface VisitorSessionValidator {

    boolean isActive(String token);

    Optional<AuthenticatedVisitor> authenticate(String token);
}
