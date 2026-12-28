package framey.member.application.port.out.session;

import java.time.Duration;
import java.util.*;

public interface VisitorSessionStore {
    // 토큰 해시에 비회원 ID 저장
    void saveAsVisitorId(
            String tokenHash,
            UUID visitorId,
            Duration timeToLive
    );

    // 만료 시간을 변경하지 않고 세션 상태만 조회
    boolean checkSessionState(String tokenHash);

    // 유효한 세션의 식별자 조회와 만료 시간 갱신
    Optional<UUID> findAndExtend(String tokenHash, Duration timeToLive);
}
