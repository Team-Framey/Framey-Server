package framey.member.infrastructure.event.publisher;

import framey.member.application.port.out.MemberEventPublisher;
import framey.member.domain.model.Member;
import framey.member.infrastructure.event.dto.MemberCreatedPayload;
import framey.messaging.application.service.OutboxRecorder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

import static framey.member.infrastructure.event.constant.MemberEventConstants.MEMBER_CREATED_ROUTING_KEY;

// 회원 이벤트를 Transactional Outbox에 기록하는 어댑터
@Component
@RequiredArgsConstructor
public class OutboxMemberEventPublisher implements MemberEventPublisher {

    private final OutboxRecorder outboxRecorder;

    // 회원 생성 이벤트를 변환하여 Outbox에 기록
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
