package framey.member.application.port.out;

import framey.member.domain.model.Member;

public interface MemberEventPublisher {

    void publishMemberCreated(Member member);
}
