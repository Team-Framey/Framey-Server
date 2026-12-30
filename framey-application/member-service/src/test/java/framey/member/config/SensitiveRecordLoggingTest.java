package framey.member.config;

import framey.member.application.dto.session.IssuedMemberToken;
import framey.member.application.dto.session.IssuedVisitorToken;
import framey.member.domain.model.session.vo.RefreshToken;
import framey.member.presentation.external.dto.request.TokenReissueRequest;
import framey.member.presentation.external.dto.response.MemberTokenResponse;
import framey.member.presentation.external.dto.response.VisitorTokenResponse;
import framey.monitoring.logging.SensitiveDataMasker;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Duration;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class SensitiveRecordLoggingTest {

    private static final String SECRET = "A".repeat(43);
    private static final Duration TTL = Duration.ofMinutes(30);

    @ParameterizedTest
    @MethodSource("sensitiveRecords")
    @DisplayName("인증 객체를 로그로 기록할 때 민감 정보가 노출되지 않는다")
    void masksSensitiveRecords(final Record value) {
        final String masked = SensitiveDataMasker.mask(value.toString());

        assertThat(masked).doesNotContain(SECRET);
    }

    private static Stream<Record> sensitiveRecords() {
        return Stream.of(
                new RefreshToken(UUID.randomUUID(), SECRET),
                new IssuedMemberToken(SECRET, SECRET, TTL),
                new IssuedVisitorToken(SECRET, TTL),
                new TokenReissueRequest(SECRET),
                new MemberTokenResponse(SECRET, SECRET, 1800),
                new VisitorTokenResponse(SECRET, 1800)
        );
    }
}
