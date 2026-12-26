package framey.member.application.port.out.event;

import framey.member.domain.model.account.Member;


public interface MemberEventPublisher {
    void publishMemberCreated(Member member);
}
