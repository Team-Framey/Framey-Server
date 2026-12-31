package framey.member.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

// Outbox 설정과 무관한 스케줄링 활성화
@EnableScheduling
@Configuration(proxyBeanMethods = false)
public class MemberSchedulingConfiguration {
}
