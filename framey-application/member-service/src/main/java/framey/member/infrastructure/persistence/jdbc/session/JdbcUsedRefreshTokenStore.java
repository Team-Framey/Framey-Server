package framey.member.infrastructure.persistence.jdbc.session;

import framey.member.application.port.out.session.UsedRefreshTokenStore;
import framey.member.domain.model.session.UsedRefreshToken;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.*;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static framey.member.infrastructure.persistence.jdbc.session.query.UsedRefreshTokenQueries.*;

@Repository
@RequiredArgsConstructor
public class JdbcUsedRefreshTokenStore implements UsedRefreshTokenStore {

    private final JdbcClient jdbcClient;

    @Override
    public void save(final UsedRefreshToken token) {
        jdbcClient.sql(INSERT)
                .param("sessionId", token.getSessionId())
                .param("tokenHash", token.getTokenHash())
                .param("requestId", token.getRequestId())
                .param("usedAt", Timestamp.from(token.getUsedAt()))
                .param("successorHash", token.getSuccessorHash())
                .param("encryptedResponse", token.getEncryptedResponse())
                .param("retryUntil", Timestamp.from(token.getRetryUntil()))
                .update();
    }

    @Override
    public Optional<UsedRefreshToken> find(final UUID sessionId, final byte[] tokenHash) {
        return jdbcClient.sql(FIND_BY_SESSION_ID_AND_TOKEN_HASH)
                .param("sessionId", sessionId)
                .param("tokenHash", tokenHash)
                .query(this::toUsedRefreshToken)
                .optional();
    }

    @Override
    public int clearExpiredResponses(final Instant now) {
        return jdbcClient.sql(CLEAR_EXPIRED_RESPONSES)
                .param("now", Timestamp.from(now))
                .update();
    }

    private UsedRefreshToken toUsedRefreshToken(final ResultSet row, final int rowNumber) throws SQLException {
        return UsedRefreshToken.restore(
                row.getObject("session_id", UUID.class),
                row.getBytes("token_hash"),
                row.getObject("request_id", UUID.class),
                row.getTimestamp("used_at").toInstant(),
                row.getBytes("successor_hash"),
                row.getString("encrypted_response"),
                row.getTimestamp("retry_until").toInstant()
        );
    }
}
