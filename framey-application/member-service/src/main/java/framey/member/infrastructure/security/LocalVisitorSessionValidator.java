package framey.member.infrastructure.security;

import framey.member.application.service.session.VisitorSessionService;
import framey.security.application.port.out.session.VisitorSessionValidator;
import framey.security.domain.model.AuthenticatedVisitor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@RequiredArgsConstructor
public class LocalVisitorSessionValidator implements VisitorSessionValidator {

    private final VisitorSessionService visitorSessionService;

    @Override
    public boolean isActive(final String token) {
        return visitorSessionService.isActive(token);
    }

    @Override
    public Optional<AuthenticatedVisitor> authenticate(final String token) {
        return visitorSessionService.authenticateAfterTimeExtend(token);
    }
}
