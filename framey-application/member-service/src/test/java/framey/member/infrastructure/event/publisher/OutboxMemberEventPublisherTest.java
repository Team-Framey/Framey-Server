package framey.member.infrastructure.event.publisher;

import framey.member.domain.constant.Provider;
import framey.member.domain.exception.MemberErrorCode;
import framey.member.domain.model.Member;
import framey.member.infrastructure.event.dto.MemberCreatedPayload;
import framey.messaging.application.service.OutboxRecorder;
import framey.web.exception.InternalException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class OutboxMemberEventPublisherTest {

    private static final Long MEMBER_ID = 10L;
    private static final String ROUTING_KEY = "member.created";

    private final OutboxRecorder outboxRecorder = mock(OutboxRecorder.class);

    private final OutboxMemberEventPublisher publisher = new OutboxMemberEventPublisher(outboxRecorder);

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    @DisplayName("회원 생성 이벤트를 Outbox에 기록한다")
    void publishMemberCreated() {
        final Member member = savedMember();

        final ArgumentCaptor<MemberCreatedPayload> captor = ArgumentCaptor.forClass(MemberCreatedPayload.class);

        publisher.publishMemberCreated(member);

        verify(outboxRecorder).record(
                any(UUID.class),
                eq(ROUTING_KEY),
                captor.capture()
        );

        final MemberCreatedPayload payload = captor.getValue();

        assertThat(payload.schemaVersion()).isEqualTo(1);
        assertThat(payload.memberId()).isEqualTo(MEMBER_ID);
        assertThat(payload.occurredAt()).isNotNull();
    }

    @Test
    @DisplayName("저장되지 않은 회원의 생성 이벤트는 발행할 수 없다")
    void rejectsUnsavedMember() {
        final Member member = createMember();

        assertThatThrownBy(() -> publisher.publishMemberCreated(member))
                .isInstanceOfSatisfying(InternalException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(MemberErrorCode.UNSAVED_MEMBER_EVENT_NOT_ALLOWED)
                )
                .hasMessage(MemberErrorCode.UNSAVED_MEMBER_EVENT_NOT_ALLOWED.getMessage());

        verifyNoInteractions(outboxRecorder);
    }

    @Test
    @DisplayName("회원 생성 이벤트는 정의된 JSON 규격으로 직렬화된다")
    void payloadJsonContract() {
        final Instant occurredAt = Instant.parse("2026-01-01T00:00:00Z");

        final MemberCreatedPayload payload = MemberCreatedPayload.from(savedMember(), occurredAt);

        final JsonNode json = jsonMapper.readTree(
                jsonMapper.writeValueAsString(payload)
        );

        assertThat(json.get("schemaVersion").asInt()).isEqualTo(1);
        assertThat(json.get("memberId").asLong()).isEqualTo(MEMBER_ID);
        assertThat(json.get("occurredAt").asText()).isEqualTo(occurredAt.toString());

        assertThat(json.size()).isEqualTo(3);
    }

    private Member savedMember() {
        final Member member = createMember();

        ReflectionTestUtils.setField(member, "memberId", MEMBER_ID);
        return member;
    }

    private Member createMember() {
        return Member.of(
                "provider-1",
                Provider.KAKAO,
                "framey@test.com"
        );
    }
}
