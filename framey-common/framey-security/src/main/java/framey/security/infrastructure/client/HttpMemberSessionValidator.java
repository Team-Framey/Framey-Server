package framey.security.infrastructure.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import framey.security.application.port.out.session.MemberSessionValidator;
import framey.security.domain.model.AuthenticatedMember;
import lombok.RequiredArgsConstructor;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.client.RestClient;

@RequiredArgsConstructor
public class HttpMemberSessionValidator implements MemberSessionValidator {

    private static final String PATH = "/api/v1/member/internal/{sessionId}?memberId={memberId}";

    private final RestClient restClient;

    @Override
    public boolean isActive(final AuthenticatedMember member) {
        return InternalSessionCall.execute(
                restClient.get().uri(PATH, member.sessionId(), member.memberId()),
                new ParameterizedTypeReference<InternalSessionCall.Payload<Status>>() {
                },
                status -> status.active() != null
        ).active();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Status(Boolean active) {
    }
}
