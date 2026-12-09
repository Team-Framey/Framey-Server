package framey.member.infrastructure.event.dto;

import framey.member.domain.exception.MemberErrorCode;
import framey.member.domain.model.Member;
import framey.web.exception.InternalException;

import java.time.Instant;
import java.util.Objects;

// 회원 생성 이벤트의 메시지 페이로드
public record MemberCreatedPayload(
        int schemaVersion,
        Long memberId,
        Instant occurredAt
) {

    private static final int SCHEMA_VERSION = 1;

    // 이벤트 페이로드 생성 조건 검증
    public MemberCreatedPayload {
        if (memberId == null) {
            throw new InternalException(
                    MemberErrorCode.UNSAVED_MEMBER_EVENT_NOT_ALLOWED
            );
        }
        Objects.requireNonNull(
                occurredAt,
                "회원 생성 이벤트의 발생 시각은 null일 수 없습니다."
        );
        if (schemaVersion < 1) {
            throw new IllegalArgumentException(
                    "이벤트 스키마 버전은 1 이상이어야 합니다."
            );
        }
    }

    // 회원 엔티티를 이벤트 페이로드로 변환
    public static MemberCreatedPayload from(
            final Member member,
            final Instant occurredAt
    ) {
        Objects.requireNonNull(
                member,
                "회원 정보는 null일 수 없습니다."
        );
        return new MemberCreatedPayload(
                SCHEMA_VERSION,
                member.getMemberId(),
                occurredAt
        );
    }
}
