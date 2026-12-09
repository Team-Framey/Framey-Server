package framey.member.application.port.out;

import framey.member.domain.model.Member;

//회원 도메인 이벤트 발행을 위한 출력 포트.
public interface MemberEventPublisher {
    void publishMemberCreated(Member member);
}
