package framey.member.application.port.out.session;

import framey.member.domain.model.session.UsedRefreshToken;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface UsedRefreshTokenStore {

    // 사용한 토큰 이력 저장
    void save(UsedRefreshToken token);

    // 세션과 토큰 해시 기준 이력 조회
    Optional<UsedRefreshToken> find(UUID sessionId, byte[] tokenHash);

    // 재시도 기간이 지난 응답만 제거, 사용 이력은 유지
    int clearExpiredResponses(Instant now);
}
