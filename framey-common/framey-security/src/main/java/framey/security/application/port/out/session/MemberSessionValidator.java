package framey.security.application.port.out.session;

import framey.security.domain.model.AuthenticatedMember;

@FunctionalInterface
public interface MemberSessionValidator {

    boolean isActive(AuthenticatedMember member);
}
