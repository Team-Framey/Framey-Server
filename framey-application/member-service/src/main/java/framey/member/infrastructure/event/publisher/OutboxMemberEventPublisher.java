package framey.member.infrastructure.event.publisher;

import framey.member.application.port.out.MemberEventPublisher;
import framey.member.domain.model.Member;
import framey.member.infrastructure.event.dto.MemberCreatedPayload;
import framey.messaging.application.service.OutboxRecorder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class OutboxMemberEventPublisher implements MemberEventPublisher {

    private static final String MEMBER_CREATED_ROUTING_KEY = "member.created";

    private final OutboxRecorder outboxRecorder;

    @Override
    public void publishMemberCreated(final Member member) {
        final MemberCreatedPayload payload =
                MemberCreatedPayload.from(member, Instant.now());

        outboxRecorder.record(
                UUID.randomUUID(),
                MEMBER_CREATED_ROUTING_KEY,
                payload
        );
    }
}
