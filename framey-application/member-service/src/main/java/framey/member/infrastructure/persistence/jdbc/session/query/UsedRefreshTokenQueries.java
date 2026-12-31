package framey.member.infrastructure.persistence.jdbc.session.query;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class UsedRefreshTokenQueries {

    public static final String INSERT = """
            insert into used_refresh_tokens (
                session_id,
                token_hash,
                request_id,
                used_at,
                successor_hash,
                encrypted_response,
                retry_until
            ) values (
                :sessionId,
                :tokenHash,
                :requestId,
                :usedAt,
                :successorHash,
                :encryptedResponse,
                :retryUntil
            )
            """;

    public static final String FIND_BY_SESSION_ID_AND_TOKEN_HASH = """
            select session_id, token_hash, request_id, used_at, successor_hash, encrypted_response, retry_until
            from used_refresh_tokens
            where session_id = :sessionId
              and token_hash = :tokenHash
            """;

    public static final String CLEAR_EXPIRED_RESPONSES = """
            with cleanup_sessions as materialized (
                select session.session_id
                from member_sessions session
                where exists (
                    select 1
                    from used_refresh_tokens used_token
                    where used_token.session_id = session.session_id
                      and used_token.encrypted_response is not null
                      and used_token.retry_until <= :now
                )
                order by session.session_id
                for update of session skip locked
            )
            update used_refresh_tokens used_token
            set encrypted_response = null
            from cleanup_sessions session
            where used_token.session_id = session.session_id
              and used_token.encrypted_response is not null
              and used_token.retry_until <= :now
            """;
}
