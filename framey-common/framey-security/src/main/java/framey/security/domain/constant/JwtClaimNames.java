package framey.security.domain.constant;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class JwtClaimNames {

    // 회원 세션 ID 클레임
    public static final String SESSION_ID = "sid";
}
