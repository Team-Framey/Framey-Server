package framey.security.infrastructure.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import framey.security.application.port.out.session.VisitorSessionValidator;
import framey.security.domain.model.AuthenticatedVisitor;
import lombok.RequiredArgsConstructor;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.client.RestClient;

import java.util.Optional;
import java.util.UUID;

@RequiredArgsConstructor
public class HttpVisitorSessionValidator implements VisitorSessionValidator {

    private static final String STATUS_PATH = "/api/v1/visitor/internal/session/status";
    private static final String VERIFY_PATH = "/api/v1/visitor/internal/verify";

    private final RestClient restClient;

    @Override
    public boolean isActive(final String token) {
        return InternalSessionCall.execute(
                restClient.get()
                        .uri(STATUS_PATH)
                        .headers(headers -> headers.setBearerAuth(token)),
                new ParameterizedTypeReference<InternalSessionCall.Payload<Status>>() {
                },
                status -> status.active() != null
        ).active();
    }

    @Override
    public Optional<AuthenticatedVisitor> authenticate(final String token) {
        final Verification verification = InternalSessionCall.execute(
                restClient.post()
                        .uri(VERIFY_PATH)
                        .headers(headers -> headers.setBearerAuth(token)),
                new ParameterizedTypeReference<InternalSessionCall.Payload<Verification>>() {
                },
                result -> result.active() != null
                        && (!result.active() || result.visitorId() != null)
        );

        return verification.active()
                ? Optional.of(new AuthenticatedVisitor(verification.visitorId()))
                : Optional.empty();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Status(Boolean active) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Verification(Boolean active, UUID visitorId) {
    }
}
