package framey.member.infrastructure.event.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import framey.member.domain.model.account.Member;
import framey.member.domain.exception.MemberErrorCode;

class MemberCreatedPayloadTest {

    private static final Instant OCCURRED_AT = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    @DisplayName("저장된 회원으로 스키마 버전 1의 페이로드를 만든다")
    void fromSavedMember() {
        final MemberCreatedPayload payload = MemberCreatedPayload.from(savedMember(10L), OCCURRED_AT);

        assertThat(payload.schemaVersion()).isEqualTo(1);
        assertThat(payload.memberId()).isEqualTo(10L);
        assertThat(payload.occurredAt()).isEqualTo(OCCURRED_AT);
    }

    @Test
    @DisplayName("식별자가 없는 회원은 서버 결함으로 거부한다")
    void rejectsUnsavedMember() {
        final Member unsaved = Member.create(
                null,
                null,
                null,
                false,
                null
        );

        assertThatThrownBy(() -> MemberCreatedPayload.from(unsaved, OCCURRED_AT))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(MemberErrorCode.UNSAVED_MEMBER_EVENT_NOT_ALLOWED.getMessage());
    }

    @Test
    @DisplayName("회원 또는 발생 시각이 null이면 거부한다")
    void rejectsNulls() {
        assertThatThrownBy(() -> MemberCreatedPayload.from(null, OCCURRED_AT))
                .isInstanceOf(NullPointerException.class);

        assertThatThrownBy(() -> MemberCreatedPayload.from(savedMember(10L), null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("스키마 버전은 1 이상이어야 한다")
    void rejectsInvalidSchemaVersion() {
        assertThatThrownBy(() -> new MemberCreatedPayload(0, 10L, OCCURRED_AT))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(MemberErrorCode.INVALID_EVENT_SCHEMA_VERSION.getMessage());
    }

    private Member savedMember(final Long memberId) {
        return Member.create(
                memberId,
                null,
                null,
                false,
                null
        );
    }
}
