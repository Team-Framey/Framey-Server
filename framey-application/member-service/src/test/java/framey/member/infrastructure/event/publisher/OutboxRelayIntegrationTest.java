package framey.member.infrastructure.event.publisher;

import framey.messaging.application.port.out.OutboxEventRepository;
import framey.messaging.application.service.OutboxCleaner;
import framey.messaging.application.service.OutboxRelay;
import framey.messaging.domain.constant.OutboxStatus;
import framey.messaging.domain.model.OutboxEvent;
import framey.messaging.infrastructure.persistence.OutboxEventJpaRepository;
import framey.messaging.infrastructure.scheduler.OutboxCleanupScheduler;
import framey.messaging.infrastructure.scheduler.OutboxRelayScheduler;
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
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class OutboxRelayIntegrationTest {

    private static final String EVENTS_EXCHANGE = "framey.events";
    private static final String PAYLOAD = "{\"value\":1}";

    private static final int RELAY_BATCH_SIZE = 100;
    private static final int CLEANUP_BATCH_SIZE = 1_000;
    private static final int CLEANUP_MAX_BATCHES = 10;

    private static final Duration RETENTION = Duration.ofDays(7);

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private OutboxCleaner cleaner;

    @Autowired
    private OutboxEventRepository repository;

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
    private ApplicationContext context;

    private final Set<Long> createdOutboxIds = new HashSet<>();

    private Queue probeQueue;
    private String routingKey;
    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        transaction = new TransactionTemplate(transactionManager);

        final String testId = UUID.randomUUID().toString();

        routingKey = "relay.test." + testId;

        probeQueue = QueueBuilder
                .nonDurable("outbox-relay-probe-" + testId)
                .autoDelete()
                .build();

        amqpAdmin.declareQueue(probeQueue);

        amqpAdmin.declareBinding(
                new Binding(
                        probeQueue.getName(),
                        Binding.DestinationType.QUEUE,
                        EVENTS_EXCHANGE,
                        routingKey,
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
    @DisplayName("테스트 프로필에서는 Outbox 스케줄러가 등록되지 않는다")
    void schedulerDisabledInTests() {
        assertThat(context.getBeansOfType(OutboxRelayScheduler.class))
                .isEmpty();

        assertThat(context.getBeansOfType(OutboxCleanupScheduler.class))
                .isEmpty();
    }

    @Test
    @DisplayName("메시징 모듈은 Spring Boot 기본 applicationTaskExecutor 를 끄지 않는다")
    void keepsBootTaskExecutor() {
        assertThat(context.containsBean("applicationTaskExecutor")).isTrue();
    }

    @Test
    @DisplayName("발행 가능한 PENDING 이벤트를 발행하고 PUBLISHED로 변경한다")
    void publishesDueEvent() {
        final OutboxEvent event = savePending(Instant.now().minusSeconds(1));

        relay.relay(RELAY_BATCH_SIZE);

        final Message received = rabbitTemplate.receive(probeQueue.getName(), 5_000);

        assertThat(received).isNotNull();

        assertThat(received.getMessageProperties().getMessageId())
                .isEqualTo(event.getEventId().toString());

        assertThat(jpaRepository.findById(event.getId()))
                .hasValueSatisfying(saved -> {
                    assertThat(saved.getStatus())
                            .isEqualTo(OutboxStatus.PUBLISHED);

                    assertThat(saved.getPublishedAt()).isNotNull();
                });
    }

    @Test
    @DisplayName("재시도 시각이 도래하지 않은 이벤트는 발행하지 않는다")
    void skipsNotYetDueEvent() {
        final OutboxEvent event = savePending(Instant.now().plusSeconds(60));

        relay.relay(RELAY_BATCH_SIZE);

        assertThat(rabbitTemplate.receive(probeQueue.getName(), 1_000)).isNull();

        assertThat(jpaRepository.findById(event.getId()))
                .hasValueSatisfying(saved -> {
                    assertThat(saved.getStatus())
                            .isEqualTo(OutboxStatus.PENDING);

                    assertThat(saved.getRetryCount()).isZero();
                });
    }

    @Test
    @DisplayName("라우팅에 실패한 이벤트는 PENDING 상태를 유지하고 재시도한다")
    void retriesUnroutableEvent() {
        final String unroutableKey = "unroutable." + UUID.randomUUID();

        final OutboxEvent event = saveEvent(
                OutboxEvent.create(
                        UUID.randomUUID(),
                        unroutableKey,
                        PAYLOAD,
                        Instant.now().minusSeconds(1)
                )
        );

        relay.relay(RELAY_BATCH_SIZE);

        assertThat(jpaRepository.findById(event.getId()))
                .hasValueSatisfying(saved -> {
                    assertThat(saved.getStatus())
                            .isEqualTo(OutboxStatus.PENDING);

                    assertThat(saved.getRetryCount()).isEqualTo(1);
                    assertThat(saved.getLastError()).isNotBlank();
                    assertThat(saved.getPublishedAt()).isNull();

                    assertThat(saved.getNextRetryAt())
                            .isAfter(event.getNextRetryAt());
                });
    }

    @Test
    @DisplayName("보관 기간이 지난 PUBLISHED 이벤트만 삭제한다")
    void deletesOnlyOldPublishedEvents() {
        final Instant now = Instant.now();

        final OutboxEvent oldPublished = savePublished(now.minus(Duration.ofDays(8)));

        final OutboxEvent recentPublished = savePublished(now.minus(Duration.ofDays(1)));

        final OutboxEvent pending = savePending(now.minus(Duration.ofDays(8)));

        final int deleted = cleaner.cleanUp(
                RETENTION,
                CLEANUP_BATCH_SIZE,
                CLEANUP_MAX_BATCHES
        );

        assertThat(deleted).isGreaterThanOrEqualTo(1);
        assertThat(jpaRepository.existsById(oldPublished.getId())).isFalse();
        assertThat(jpaRepository.existsById(recentPublished.getId())).isTrue();
        assertThat(jpaRepository.existsById(pending.getId())).isTrue();
    }

    private OutboxEvent savePending(final Instant nextRetryAt) {
        return saveEvent(
                OutboxEvent.create(
                        UUID.randomUUID(),
                        routingKey,
                        PAYLOAD,
                        nextRetryAt
                )
        );
    }

    private OutboxEvent savePublished(final Instant publishedAt) {
        final OutboxEvent event = OutboxEvent.create(
                UUID.randomUUID(),
                routingKey,
                PAYLOAD,
                publishedAt
        );

        event.markPublished(publishedAt);

        return saveEvent(event);
    }

    private OutboxEvent saveEvent(final OutboxEvent event) {
        final OutboxEvent saved = transaction.execute(
                status -> repository.save(event)
        );

        assertThat(saved).isNotNull();
        createdOutboxIds.add(saved.getId());
        return saved;
    }
}
