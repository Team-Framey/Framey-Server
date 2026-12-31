package framey.member.config;

import framey.member.infrastructure.security.LocalMemberSessionValidator;
import framey.member.infrastructure.security.LocalVisitorSessionValidator;
import framey.security.application.port.out.limiter.RateLimiter;
import framey.security.application.port.out.session.MemberSessionValidator;
import framey.security.application.port.out.session.VisitorSessionValidator;
import framey.security.infrastructure.limiter.RedisRateLimiter;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class SessionBeanRegistrationTest {

    @Autowired
    private RateLimiter rateLimiter;
    @Autowired
    private MemberSessionValidator memberSessionValidator;
    @Autowired
    private VisitorSessionValidator visitorSessionValidator;

    @Test
    @DisplayName("회원 서비스는 Redis 발급 제한과 로컬 세션 검증을 사용한다")
    void registersLocalValidators() {
        assertThat(rateLimiter).isInstanceOf(RedisRateLimiter.class);
        assertThat(memberSessionValidator).isInstanceOf(LocalMemberSessionValidator.class);
        assertThat(visitorSessionValidator).isInstanceOf(LocalVisitorSessionValidator.class);
    }
}
