package framey.member.infrastructure.persistence.jpa.session;

import framey.member.domain.model.session.MemberSession;
import framey.member.domain.model.session.constant.SessionRevokeReason;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

interface MemberSessionJpaRepository extends JpaRepository<MemberSession, UUID> {

    // 재발급·로그아웃 동시 처리를 막는 행 잠금
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from MemberSession s where s.sessionId = :sessionId")
    Optional<MemberSession> findByIdForUpdate(@Param("sessionId") UUID sessionId);

    boolean existsBySessionIdAndMemberIdAndRevokedAtIsNullAndExpiresAtAfter(
            UUID sessionId, Long memberId, Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update MemberSession s
            set s.revokedAt = :now, s.revokeReason = :reason, s.updatedAt = :now
            where s.memberId = :memberId and s.revokedAt is null
            """)
    void revokeAll(
            @Param("memberId") Long memberId,
            @Param("reason") SessionRevokeReason reason,
            @Param("now") Instant now
    );
}
