package framey.redis.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(classes = RedisRetryAutoConfigurationTest.TestApplication.class)
@ActiveProfiles("test")
class RedisRetryAutoConfigurationTest {

    @Autowired
    private StringRedisTemplate redisTemplate;
    @Autowired
    private RetryTemplate redisRetryTemplate;

    @Test
    @DisplayName("설정한 접속 정보로 Redis에 값을 저장하고 조회한다")
    void storesAndReadsValue() throws Exception {
        final String key = "test:" + UUID.randomUUID();

        redisTemplate.opsForValue().set(key, "value", Duration.ofSeconds(10));

        assertThat(redisRetryTemplate.execute(() -> redisTemplate.opsForValue().get(key))).isEqualTo("value");
        redisTemplate.delete(key);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {
    }
}
