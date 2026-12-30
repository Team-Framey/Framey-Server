package framey.member.application.port.out.session;

import framey.member.domain.model.session.MemberSession;
import framey.member.domain.model.session.constant.SessionRevokeReason;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface MemberSessionStore {

    // 신규 세션 저장
    MemberSession save(MemberSession session);

    // 동시 요청 방지를 위한 잠금 조회
    Optional<MemberSession> findByIdForUpdate(UUID sessionId);

    // 활성 세션 존재 여부 확인
    boolean isActive(UUID sessionId, Long memberId, Instant now);

    // 회원의 전체 세션 폐기
    void revokeAll(Long memberId, SessionRevokeReason reason, Instant now);
}
