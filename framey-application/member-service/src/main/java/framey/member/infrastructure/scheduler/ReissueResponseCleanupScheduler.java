package framey.member.infrastructure.scheduler;

import framey.member.application.service.session.MemberSessionService;
import framey.messaging.infrastructure.logging.BackgroundTraceId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ReissueResponseCleanupScheduler {

    private final MemberSessionService memberSessionService;

    // 만료된 재발급 응답 주기적 정리
    @Scheduled(
            initialDelayString = "${framey.auth.member.cleanup-delay}",
            fixedDelayString = "${framey.auth.member.cleanup-delay}"
    )
    public void cleanUp() {
        try (var ignored = BackgroundTraceId.open("reissue-cleanup")) {
            try {
                final int cleared = memberSessionService.clearExpiredResponses();

                if (cleared > 0) {
                    log.info("토큰 재발급 응답 정리 완료: {}건", cleared);
                }
            } catch (RuntimeException e) {
                log.error("토큰 재발급 응답 정리 실패", e);
            }
        }
    }
}
