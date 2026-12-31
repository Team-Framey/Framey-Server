package framey.member.application.service.session;

import framey.member.application.dto.session.IssuedMemberToken;
import framey.member.application.exception.RefreshTokenReusedException;
import framey.member.application.port.out.session.MemberSessionStore;
import framey.member.application.port.out.session.UsedRefreshTokenStore;
import framey.member.application.port.out.token.AccessTokenIssuer;
import framey.member.application.port.out.token.ReissueResponseCipher;
import framey.member.config.properties.MemberTokenProperties;
import framey.member.domain.model.session.MemberSession;
import framey.member.domain.model.session.UsedRefreshToken;
import framey.member.domain.model.session.constant.SessionRevokeReason;
import framey.member.domain.model.session.vo.RefreshToken;
import framey.security.application.port.out.token.SecretProvider;
import framey.security.domain.exception.AuthErrorCode;
import framey.web.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MemberSessionService {

    private final MemberSessionStore sessionStore;
    private final UsedRefreshTokenStore usedTokenStore;
    private final AccessTokenIssuer accessTokenIssuer;
    private final ReissueResponseCipher responseCipher;
    private final SecretProvider secretProvider;
    private final MemberTokenProperties properties;

    // 로그인 시 신규 세션 생성과 토큰 발급
    @Transactional
    public IssuedMemberToken issueMemberToken(final Long memberId) {
        final Instant now = Instant.now();
        final String secret = secretProvider.generate();
        final byte[] tokenHash = secretProvider.hash(secret);
        final MemberSession session = sessionStore.save(MemberSession.create(memberId, tokenHash, now));

        return createToken(session, secret, now);
    }

    // 토큰 재발급, 재사용 감지 시 세션 폐기 기록 유지
    @Transactional(noRollbackFor = RefreshTokenReusedException.class)
    public IssuedMemberToken reissueMemberToken(final String refreshToken, final UUID requestId) {
        final RefreshToken token = RefreshToken.parse(refreshToken)
                .orElseThrow(MemberSessionService::inactiveSession);

        final MemberSession session = sessionStore.findByIdForUpdate(token.sessionId())
                .orElseThrow(MemberSessionService::inactiveSession);

        final Instant now = Instant.now();

        if (!session.isActive(now)) {
            throw inactiveSession();
        }

        final byte[] tokenHash = secretProvider.hash(token.secret());

        // 현재 토큰의 정상 재발급
        if (session.matches(tokenHash)) {
            return rotate(session, token, requestId, now);
        }

        // 이미 사용한 토큰의 재시도 또는 재사용 판별
        final UsedRefreshToken usedToken = usedTokenStore.find(session.getSessionId(), tokenHash)
                .orElseThrow(MemberSessionService::inactiveSession);

        return handleUsedToken(session, usedToken, token.secret(), requestId, now);
    }

    // 현재 기기 세션 폐기
    @Transactional
    public void logout(final UUID sessionId) {
        sessionStore.findByIdForUpdate(sessionId)
                .ifPresent(session -> session.logout(Instant.now()));
    }

    // 탈퇴 회원의 전체 세션 폐기
    @Transactional
    public void revokeAll(final Long memberId) {
        sessionStore.revokeAll(memberId, SessionRevokeReason.MEMBER_WITHDRAWN, Instant.now());
    }

    public boolean isActive(final UUID sessionId, final Long memberId) {
        return sessionStore.isActive(sessionId, memberId, Instant.now());
    }

    // 재시도 기간이 지난 재발급 응답 정리
    @Transactional
    public int clearExpiredResponses() {
        return usedTokenStore.clearExpiredResponses(Instant.now());
    }

    private IssuedMemberToken rotate(
            final MemberSession session,
            final RefreshToken token,
            final UUID requestId,
            final Instant now
    ) {
        final String newSecret = secretProvider.generate();
        final byte[] newHash = secretProvider.hash(newSecret);
        final IssuedMemberToken issued = createToken(session, newSecret, now);

        // 응답 유실 대비 최초 응답 보관
        final String encryptedResponse = responseCipher.encrypt(issued, token.secret(), requestId);

        final UsedRefreshToken usedToken = session.rotate(
                newHash,
                requestId,
                encryptedResponse,
                properties.reissueRetryWindow(),
                now
        );

        usedTokenStore.save(usedToken);

        return issued;
    }

    private IssuedMemberToken handleUsedToken(
            final MemberSession session,
            final UsedRefreshToken usedToken,
            final String secret,
            final UUID requestId,
            final Instant now
    ) {
        // 동일 요청의 재시도에 최초 응답 반환
        if (session.canRetry(usedToken, requestId, now)) {
            return responseCipher.decrypt(usedToken.getEncryptedResponse(), secret, usedToken.getRequestId());
        }

        // 토큰 도난 의심에 따른 세션 폐기
        session.revokeForTokenReuse(now);
        throw new RefreshTokenReusedException();
    }

    private IssuedMemberToken createToken(final MemberSession session, final String secret, final Instant now) {
        final String accessToken = accessTokenIssuer.issue(session.getMemberId(), session.getSessionId(), now);
        final String refreshToken = new RefreshToken(session.getSessionId(), secret).value();

        return new IssuedMemberToken(accessToken, refreshToken, properties.accessTokenTtl());
    }

    private static BusinessException inactiveSession() {
        return new BusinessException(AuthErrorCode.SESSION_INACTIVE);
    }
}
