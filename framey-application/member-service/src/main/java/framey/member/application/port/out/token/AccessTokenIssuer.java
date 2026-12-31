package framey.member.application.port.out.token;

import java.time.Instant;
import java.util.UUID;

public interface AccessTokenIssuer {

    String issue(Long memberId, UUID sessionId, Instant now);
}
