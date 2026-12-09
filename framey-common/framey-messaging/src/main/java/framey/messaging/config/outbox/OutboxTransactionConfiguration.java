package framey.messaging.config.outbox;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
public class OutboxTransactionConfiguration {

    @Bean(defaultCandidate = false)
    public TransactionTemplate outboxTransactionTemplate(final PlatformTransactionManager transactionManager) {

        final TransactionTemplate template = new TransactionTemplate(
                transactionManager
        );
        template.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW
        );
        return template;
    }
}
