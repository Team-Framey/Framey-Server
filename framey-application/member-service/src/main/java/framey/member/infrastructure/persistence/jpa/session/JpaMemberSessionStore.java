package framey.member.infrastructure.persistence.jpa.session;

import framey.member.application.port.out.session.MemberSessionStore;
import framey.member.domain.model.session.MemberSession;
import framey.member.domain.model.session.constant.SessionRevokeReason;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class JpaMemberSessionStore implements MemberSessionStore {

    private final MemberSessionJpaRepository repository;

    @Override
    public MemberSession save(final MemberSession session) {
        return repository.save(session);
    }

    @Override
    public Optional<MemberSession> findByIdForUpdate(final UUID sessionId) {
        return repository.findByIdForUpdate(sessionId);
    }

    @Override
    public boolean isActive(final UUID sessionId, final Long memberId, final Instant now) {
        return repository.existsBySessionIdAndMemberIdAndRevokedAtIsNullAndExpiresAtAfter(
                sessionId, memberId, now);
    }

    @Override
    public void revokeAll(final Long memberId, final SessionRevokeReason reason, final Instant now) {
        repository.revokeAll(memberId, reason, now);
    }
}
