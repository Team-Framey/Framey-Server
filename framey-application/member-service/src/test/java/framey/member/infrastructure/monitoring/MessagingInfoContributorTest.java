package framey.member.infrastructure.monitoring;

import framey.messaging.config.properties.MessagingProperties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.info.Info;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.mock.env.MockEnvironment;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MessagingInfoContributorTest {
    @Test
    @DisplayName("바인딩된 메시징 설정과 스케줄러 상태만 운영 정보에 노출한다")
    void contributesBoundSettingsWithoutSecrets() {
        var source = new MapConfigurationPropertySource(Map.of(
                "framey.messaging.rabbit.confirm-timeout",
                "7s",
                "framey.messaging.outbox.publish-lease",
                "40s"
        ));
        var properties = new Binder(source).bindOrCreate(
                "framey.messaging", Bindable.of(MessagingProperties.class));
        var environment = new MockEnvironment()
                .withProperty("framey.messaging.outbox.scheduling.enabled", "false")
                .withProperty("DEV_DB_PASSWORD", "not-for-info");
        var builder = new Info.Builder();

        new MessagingInfoContributor(properties, environment).contribute(builder);

        assertThat(builder.build().getDetails()).containsOnlyKeys("frameyMessaging");
        assertThat(builder.build().getDetails().get("frameyMessaging"))
                .isInstanceOfSatisfying(Map.class, values -> {
                    assertThat(values.get("confirmTimeoutMillis")).isEqualTo(7000L);
                    assertThat(values.get("publishLeaseMillis")).isEqualTo(40000L);
                    assertThat(values.get("schedulingEnabled")).isEqualTo(false);
                    assertThat(values.toString()).doesNotContain("not-for-info", "DEV_DB_PASSWORD");
                });
    }
}
