package framey.member.infrastructure.security;

import framey.member.application.service.session.MemberSessionService;
import framey.security.application.port.out.session.MemberSessionValidator;
import framey.security.domain.model.AuthenticatedMember;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class LocalMemberSessionValidator implements MemberSessionValidator {

    private final MemberSessionService memberSessionService;

    @Override
    public boolean isActive(final AuthenticatedMember member) {
        return memberSessionService.isActive(member.sessionId(), member.memberId());
    }
}
