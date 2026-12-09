package framey.messaging.config.outbox;

import framey.messaging.application.port.out.OutboxEventRepository;
import framey.messaging.infrastructure.persistence.OutboxEventJpaRepository;
import framey.messaging.infrastructure.persistence.OutboxEventRepositoryAdapter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OutboxPersistenceConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public OutboxEventRepository outboxEventRepository(
            final OutboxEventJpaRepository jpaRepository
    ) {
        return new OutboxEventRepositoryAdapter(
                jpaRepository
        );
    }
}
