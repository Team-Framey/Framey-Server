package framey.member.infrastructure.event.publisher;

import framey.messaging.config.properties.MessagingProperties;
import framey.messaging.infrastructure.scheduler.OutboxCleanupScheduler;
import framey.messaging.infrastructure.scheduler.OutboxRelayScheduler;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "framey.messaging.outbox.scheduling.enabled=true",
        "framey.messaging.outbox.relay.initial-delay=1h",
        "framey.messaging.outbox.cleanup.initial-delay=1h",
        "framey.messaging.outbox.cleanup.retention=3d"
})
@ActiveProfiles("test")
class OutboxSchedulingWiringIntegrationTest {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private MessagingProperties properties;

    @Test
    @DisplayName("스케줄링을 켜면 Outbox 전용 스케줄러와 Relay·정리 스케줄러가 등록된다")
    void registersOutboxSchedulers() {
        assertThat(context.getBeansOfType(OutboxRelayScheduler.class)).hasSize(1);
        assertThat(context.getBeansOfType(OutboxCleanupScheduler.class)).hasSize(1);
        assertThat(context.getBean("outboxTaskScheduler", ThreadPoolTaskScheduler.class)).isNotNull();
    }

    @Test
    @DisplayName("framey.messaging 설정이 MessagingProperties 에 바인딩된다")
    void bindsMessagingProperties() {
        assertThat(properties.outbox().cleanup().retention()).isEqualTo(Duration.ofDays(3));
        assertThat(properties.outbox().relay().batchSize()).isEqualTo(100);
        assertThat(properties.rabbit().confirmTimeout()).isEqualTo(Duration.ofSeconds(5));
        assertThat(properties.executor().maxPoolSize()).isEqualTo(4);
    }
}
