package framey.member.application.service.session;

import framey.member.application.dto.session.IssuedVisitorToken;
import framey.member.application.port.out.session.VisitorSessionStore;
import framey.member.config.properties.VisitorSessionProperties;
import framey.security.application.port.out.token.SecretProvider;
import framey.security.domain.model.AuthenticatedVisitor;
import framey.security.domain.model.VisitorTokenFormat;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class VisitorSessionService {

    private final VisitorSessionStore visitorSessionStore;
    private final SecretProvider secretProvider;
    private final VisitorTokenIssueLimiter issueLimiter;
    private final VisitorSessionProperties properties;

    public IssuedVisitorToken publishVisitorToken(final String clientIp) {
        issueLimiter.check(clientIp);

        final String token = VisitorTokenFormat.PREFIX + secretProvider.generate();
        visitorSessionStore.saveAsVisitorId(hash(token), UUID.randomUUID(), properties.idleTimeout());

        return new IssuedVisitorToken(token, properties.idleTimeout());
    }

    public boolean isActive(final String token) {
        return VisitorTokenFormat.matches(token) && visitorSessionStore.checkSessionState(hash(token));
    }

    public Optional<AuthenticatedVisitor> authenticateAfterTimeExtend(final String token) {
        if (!VisitorTokenFormat.matches(token)) {
            return Optional.empty();
        }

        return visitorSessionStore.findAndExtend(hash(token), properties.idleTimeout())
                .map(AuthenticatedVisitor::new);
    }

    private String hash(final String token) {
        return HexFormat.of().formatHex(secretProvider.hash(token));
    }
}
