package framey.member.infrastructure.event.dto;

import framey.member.domain.exception.MemberErrorCode;
import framey.member.domain.model.Member;
import framey.web.exception.BusinessException;

import java.time.Instant;
import java.util.Objects;

public record MemberCreatedPayload(
        int schemaVersion,
        Long memberId,
        Instant occurredAt
) {

    private static final int SCHEMA_VERSION = 1;

    public static MemberCreatedPayload from(
            final Member member,
            final Instant occurredAt
    ) {
        if (member.getMemberId() == null) {
            throw new BusinessException(
                    MemberErrorCode.UNSAVED_MEMBER_EVENT_NOT_ALLOWED
            );
        }
        return new MemberCreatedPayload(
                SCHEMA_VERSION,
                member.getMemberId(),
                Objects.requireNonNull(occurredAt)
        );
    }
}
