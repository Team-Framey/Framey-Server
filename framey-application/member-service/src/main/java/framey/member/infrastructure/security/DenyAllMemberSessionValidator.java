package framey.member.infrastructure.security;

import framey.security.application.port.out.session.MemberSessionValidator;
import framey.security.domain.model.AuthenticatedMember;
import org.springframework.stereotype.Component;

// 회원 세션 검증을 구현할 때 이 임시 구현체를 교체한다.
@Component
public class DenyAllMemberSessionValidator implements MemberSessionValidator {

    @Override
    public boolean isActive(final AuthenticatedMember member) {
        return false;
    }
}
