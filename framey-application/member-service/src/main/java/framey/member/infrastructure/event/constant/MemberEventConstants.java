package framey.member.infrastructure.event.constant;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

// 회원 이벤트 라우팅 키 정의
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class MemberEventConstants {

    public static final String MEMBER_CREATED_ROUTING_KEY = "member.created";
}
