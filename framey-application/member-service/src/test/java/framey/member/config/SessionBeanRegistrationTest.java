package framey.member.config;

import framey.member.MemberServiceApplication;
import framey.member.application.port.out.session.VisitorSessionStore;
import framey.member.infrastructure.security.LocalVisitorSessionValidator;
import framey.messaging.application.service.OutboxRecorder;
import framey.security.application.port.out.limiter.RateLimiter;
import framey.security.application.port.out.session.MemberSessionValidator;
import framey.security.application.port.out.session.VisitorSessionValidator;
import framey.security.application.port.out.token.SecretProvider;
import framey.security.domain.model.AuthenticatedMember;
import framey.security.infrastructure.limiter.RedisRateLimiter;
import framey.security.infrastructure.token.SecureSecretProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Clock;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class SessionBeanRegistrationTest {

    @Test
    @DisplayName("회원 서비스는 Redis 발급 제한과 로컬 비회원 검증을 사용하고 회원 인증은 거부한다")
    void registersLocalValidators() {
        new ApplicationContextRunner()
                .withUserConfiguration(MemberServiceApplication.class)
                .withPropertyValues(
                        "spring.boot.enableautoconfiguration=false",
                        "framey.auth.visitor.idle-timeout=30m",
                        "framey.auth.visitor.issue-limit=20",
                        "framey.auth.visitor.issue-window=10m"
                )
                .withBean(Clock.class, Clock::systemUTC)
                .withBean(OutboxRecorder.class, () -> mock(OutboxRecorder.class))
                .withBean(StringRedisTemplate.class, () -> mock(StringRedisTemplate.class))
                .withBean("redisRetryTemplate", RetryTemplate.class, RetryTemplate::new)
                .withBean(SecretProvider.class, SecureSecretProvider::new)
                .run(context -> {
                    assertThat(context).hasSingleBean(VisitorSessionStore.class)
                            .hasSingleBean(RateLimiter.class)
                            .hasSingleBean(VisitorSessionValidator.class)
                            .hasSingleBean(MemberSessionValidator.class);
                    assertThat(context.getBean(RateLimiter.class)).isInstanceOf(RedisRateLimiter.class);
                    assertThat(context.getBean(VisitorSessionValidator.class))
                            .isInstanceOf(LocalVisitorSessionValidator.class);

                    final AuthenticatedMember member = new AuthenticatedMember(1L, UUID.randomUUID());
                    assertThat(context.getBean(MemberSessionValidator.class).isActive(member)).isFalse();
                });
    }
}
