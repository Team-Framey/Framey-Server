package framey.member.infrastructure.event.publisher;

import framey.member.application.port.out.event.MemberEventPublisher;
import framey.member.domain.model.account.Member;
import framey.member.infrastructure.event.dto.MemberCreatedPayload;
import framey.messaging.application.service.OutboxRecorder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.UUID;

import static framey.member.infrastructure.event.constant.MemberRoutingKeys.MEMBER_CREATED_ROUTING_KEY;

@Component
@RequiredArgsConstructor
public class OutboxMemberEventPublisher implements MemberEventPublisher {

    private final OutboxRecorder outboxRecorder;
    private final Clock clock;

    @Override
    public void publishMemberCreated(final Member member) {
        final MemberCreatedPayload payload = MemberCreatedPayload.from(member, clock.instant());

        outboxRecorder.record(
                UUID.randomUUID(),
                MEMBER_CREATED_ROUTING_KEY,
                payload
        );
    }
}
