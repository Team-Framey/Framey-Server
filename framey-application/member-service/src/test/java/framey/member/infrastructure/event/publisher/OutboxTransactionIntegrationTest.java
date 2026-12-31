package framey.member.infrastructure.event.publisher;

import org.junit.jupiter.api.DisplayName;
import com.zaxxer.hikari.HikariDataSource;

import framey.messaging.application.port.out.OutboxEventRepository;
import framey.messaging.application.service.OutboxPublisher;
import framey.messaging.application.service.OutboxRecorder;
import framey.messaging.domain.constant.OutboxStatus;
import framey.messaging.domain.model.OutboxEvent;
import framey.messaging.infrastructure.persistence.OutboxEventJpaRepository;
import framey.messaging.infrastructure.rabbit.factory.RabbitEventMessageFactory;
import framey.messaging.infrastructure.rabbit.publisher.RabbitMessagePublisher;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

@SpringBootTest
@ActiveProfiles("test")
class OutboxTransactionIntegrationTest {

    @Autowired
    private OutboxEventRepository repository;
    @SuppressWarnings("SpringJavaInjectionPointsAutowiringInspection")
    @Autowired
    private OutboxEventJpaRepository jpaRepository;
    @Autowired
    private OutboxRecorder recorder;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    @Qualifier("outboxTransactionTemplate")
    private TransactionTemplate outboxTransaction;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private JdbcTemplate jdbc;

    private final Set<Long> createdIds = new HashSet<>();
    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        transaction = new TransactionTemplate(transactionManager);
    }

    @AfterEach
    void tearDown() {
        jpaRepository.deleteAllByIdInBatch(createdIds);
    }

    @DisplayName("Outbox 기록은 기존 트랜잭션이 없으면 거부한다")
    @Test
    void recorderRequiresExistingTransaction() {
        assertThatThrownBy(() -> recorder.record(UUID.randomUUID(), "test.created", new Object()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @DisplayName("잠긴 행은 기다리지 않고 건너뛰며 잠금 해제 후에는 선점할 수 있다")
    @Test
    void skipsLockedRowWithoutWaitingAndCanClaimAfterRelease() throws Exception {
        final Long id = savePending();
        final CountDownLatch locked = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);

        try (final var worker = Executors.newSingleThreadExecutor()) {
            final var locking = worker.submit(() -> transaction.executeWithoutResult(status -> {
                assertThat(repository.findDueByIdForUpdate(id, Instant.now())).isPresent();
                locked.countDown();
                await(release);
            }));
            try {
                assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();
                transaction.executeWithoutResult(status -> {
                    jdbc.execute("SET LOCAL statement_timeout = '2s'");

                    assertThat(repository.findDueByIdForUpdate(id, Instant.now())).isEmpty();
                });
            } finally {
                release.countDown();
            }
            locking.get(5, TimeUnit.SECONDS);
        }

        transaction.executeWithoutResult(status ->
                assertThat(repository.findDueByIdForUpdate(id, Instant.now())).isPresent());
    }

    @DisplayName("현재 선점 토큰이 일치할 때만 발행 결과를 반영한다")
    @Test
    void appliesResultOnlyForCurrentClaimToken() {
        final Long id = savePending();
        final UUID oldToken = UUID.randomUUID();
        final UUID currentToken = UUID.randomUUID();
        transaction.executeWithoutResult(status -> repository.findDueByIdForUpdate(id, Instant.now())
                .orElseThrow().claim(oldToken, Instant.now().minusSeconds(1)));
        transaction.executeWithoutResult(status -> repository.findDueByIdForUpdate(id, Instant.now())
                .orElseThrow().claim(currentToken, Instant.now().plusSeconds(30)));

        transaction.executeWithoutResult(status -> {
            assertThat(repository.findClaimedByIdForUpdate(id, oldToken)).isEmpty();
            assertThat(repository.findClaimedByIdForUpdate(id, currentToken))
                    .hasValueSatisfying(event -> event.markPublished(Instant.now()));
        });

        assertThat(jpaRepository.findById(id)).hasValueSatisfying(event -> {
            assertThat(event.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
            assertThat(event.getClaimToken()).isNull();
        });
        transaction.executeWithoutResult(status ->
                assertThat(repository.findClaimedByIdForUpdate(id, currentToken)).isEmpty());
    }

    @DisplayName("재시도 시각 이전이거나 이미 발행된 이벤트는 선점하지 않는다")
    @Test
    void doesNotClaimFutureOrPublishedEvents() {
        final Long id = savePending();
        transaction.executeWithoutResult(status -> {
            assertThat(repository.findDueByIdForUpdate(id, Instant.now().minusSeconds(60))).isEmpty();
            repository.findDueByIdForUpdate(id, Instant.now()).orElseThrow().markPublished(Instant.now());
        });
        transaction.executeWithoutResult(status ->
                assertThat(repository.findDueByIdForUpdate(id, Instant.now())).isEmpty());
    }

    @DisplayName("브로커 confirm 대기 중에는 DB 잠금과 커넥션을 점유하지 않는다")
    @Test
    void releasesDatabaseLockAndConnectionWhileWaitingForConfirm() throws Exception {
        final Long id = savePending();
        final CountDownLatch confirming = new CountDownLatch(1);
        final AtomicReference<CorrelationData> correlation = new AtomicReference<>();
        final RabbitTemplate rabbit = mock(RabbitTemplate.class);
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(TransactionSynchronizationManager.hasResource(dataSource)).isFalse();
            correlation.set(invocation.getArgument(3));
            confirming.countDown();
            return null;
        }).when(rabbit).send(
                anyString(),
                anyString(),
                any(Message.class),
                any(CorrelationData.class)
        );
        final RabbitMessagePublisher messagePublisher = new RabbitMessagePublisher(
                rabbit, new RabbitEventMessageFactory(), Duration.ofSeconds(15));
        final OutboxPublisher publisher = new OutboxPublisher(
                repository,
                messagePublisher,
                outboxTransaction,
                Duration.ofSeconds(30)
        );

        try (final var worker = Executors.newSingleThreadExecutor()) {
            final var publishing = worker.submit(() -> publisher.publish(id));
            try {
                assertThat(confirming.await(5, TimeUnit.SECONDS)).isTrue();
                assertThat(publishing.isDone()).isFalse();
                assertThat(correlation.get().getFuture().isDone()).isFalse();
                assertThat(dataSource.unwrap(HikariDataSource.class).getHikariPoolMXBean().getActiveConnections())
                        .isZero();
                transaction.executeWithoutResult(status -> {
                    jdbc.queryForObject("SELECT id FROM outbox_event WHERE id = ? FOR UPDATE NOWAIT", Long.class, id);

                    assertThat(jpaRepository.findById(id)).hasValueSatisfying(event -> {
                        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
                        assertThat(event.getClaimToken()).isNotNull();
                        assertThat(event.getPublishedAt()).isNull();
                    });
                });
            } finally {
                if (correlation.get() != null) {
                    correlation.get().getFuture().complete(new CorrelationData.Confirm(true, null));
                }
            }
            publishing.get(5, TimeUnit.SECONDS);
        }

        assertThat(jpaRepository.findById(id)).hasValueSatisfying(event -> {
            assertThat(event.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
            assertThat(event.getPublishedAt()).isNotNull();
            assertThat(event.getClaimToken()).isNull();
        });
    }

    private Long savePending() {
        final OutboxEvent saved = transaction.execute(status -> repository.save(OutboxEvent.create(
                UUID.randomUUID(),
                "transaction.test",
                "{}",
                Instant.now().minusSeconds(1)
        )));

        assertThat(saved).isNotNull();
        createdIds.add(saved.getId());
        return saved.getId();
    }

    private static void await(final CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
