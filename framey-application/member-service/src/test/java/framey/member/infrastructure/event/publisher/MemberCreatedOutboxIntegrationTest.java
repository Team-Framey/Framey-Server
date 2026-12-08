package framey.member.infrastructure.event.publisher;

import framey.member.application.port.out.MemberEventPublisher;
import framey.member.domain.constant.Provider;
import framey.member.domain.model.Member;
import framey.messaging.domain.constant.OutboxStatus;
import framey.messaging.domain.model.OutboxEvent;
import framey.messaging.infrastructure.persistence.OutboxEventJpaRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

@SpringBootTest
@ActiveProfiles("test")
class MemberCreatedOutboxIntegrationTest {

    private static final String EVENTS_EXCHANGE = "framey.events";
    private static final String ROUTING_KEY = "member.created";

    @Autowired
    private MemberEventPublisher memberEventPublisher;

    @SuppressWarnings("SpringJavaInjectionPointsAutowiringInspection")
    @Autowired
    private OutboxEventJpaRepository jpaRepository;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private AmqpAdmin amqpAdmin;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private ObjectMapper objectMapper;

    private final Set<Long> createdOutboxIds = new HashSet<>();

    private Queue probeQueue;
    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        transaction = new TransactionTemplate(transactionManager);

        probeQueue = QueueBuilder
                .nonDurable("member-outbox-probe-" + UUID.randomUUID())
                .autoDelete()
                .build();

        amqpAdmin.declareQueue(probeQueue);

        amqpAdmin.declareBinding(
                new Binding(
                        probeQueue.getName(),
                        Binding.DestinationType.QUEUE,
                        EVENTS_EXCHANGE,
                        ROUTING_KEY,
                        null
                )
        );
    }

    @AfterEach
    void tearDown() {
        amqpAdmin.deleteQueue(probeQueue.getName());
        jpaRepository.deleteAllByIdInBatch(createdOutboxIds);
    }

    @Test
    @DisplayName("회원 생성 이벤트는 트랜잭션 커밋 이후 RabbitMQ로 발행된다")
    void publishesAfterCommit() {
        final Member member = createMember(10L);

        transaction.executeWithoutResult(status -> {
            memberEventPublisher.publishMemberCreated(member);

            assertThat(rabbitTemplate.receive(probeQueue.getName()))
                    .isNull();
        });

        final Message received = rabbitTemplate.receive(probeQueue.getName(), 10_000);

        assertThat(received).isNotNull();

        final UUID eventId = UUID.fromString(
                received.getMessageProperties().getMessageId()
        );

        final OutboxEvent event = jpaRepository.findByEventId(eventId)
                .orElseThrow();

        createdOutboxIds.add(event.getId());

        final JsonNode payload = objectMapper.readTree(received.getBody());

        assertThat(received.getMessageProperties().getHeaders())
                .containsEntry("eventType", ROUTING_KEY);

        assertThat(payload.get("schemaVersion").asInt()).isEqualTo(1);
        assertThat(payload.get("memberId").asLong()).isEqualTo(10L);
        assertThat(payload.get("occurredAt").asText()).isNotBlank();

        await()
                .atMost(Duration.ofSeconds(10))
                .untilAsserted(() ->
                        assertThat(jpaRepository.findByEventId(eventId))
                                .hasValueSatisfying(outbox ->
                                        assertThat(outbox.getStatus())
                                                .isEqualTo(OutboxStatus.PUBLISHED)
                                )
                );
    }

    @Test
    @DisplayName("비즈니스 트랜잭션이 롤백되면 Outbox 기록과 메시지 발행도 취소된다")
    void rollsBackOutbox() {
        final Member member = createMember(11L);
        final long beforeCount = jpaRepository.count();

        transaction.executeWithoutResult(status -> {
            memberEventPublisher.publishMemberCreated(member);

            assertThat(jpaRepository.count())
                    .isEqualTo(beforeCount + 1);

            status.setRollbackOnly();
        });

        assertThat(jpaRepository.count()).isEqualTo(beforeCount);
        assertThat(rabbitTemplate.receive(probeQueue.getName(), 1_000))
                .isNull();
    }

    @Test
    @DisplayName("트랜잭션 없이 회원 생성 이벤트를 발행할 수 없다")
    void requiresTransaction() {
        final Member member = createMember(12L);

        assertThatThrownBy(() ->
                memberEventPublisher.publishMemberCreated(member)
        ).isInstanceOf(IllegalTransactionStateException.class);
    }

    private Member createMember(final Long memberId) {
        final Member member = Member.of(
                UUID.randomUUID().toString(),
                Provider.KAKAO,
                "framey@test.com"
        );

        ReflectionTestUtils.setField(member, "memberId", memberId);

        return member;
    }
}
