package framey.member.infrastructure.persistence;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class ServiceRepositoryScanIntegrationTest {

    @Autowired
    private ApplicationContext context;

    @Test
    @DisplayName("messaging 모듈이 있어도 서비스 자체 JPA Repository가 스캔된다")
    void scansServiceOwnRepositories() {
        assertThat(context.getBeansOfType(ServiceScanProbeRepository.class)).hasSize(1);
    }
}
