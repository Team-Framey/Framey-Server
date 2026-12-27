package framey.archive.infrastructure.scheduler;

import java.util.UUID;

import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Scheduled;

import framey.archive.application.service.ArchiveImageCleaner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RequiredArgsConstructor
public class ArchiveImageCleanupScheduler {

    private final ArchiveImageCleaner cleaner;
    private final int maxPerRun;

    @Scheduled(
            initialDelayString = "${framey.archive.image-cleanup.fixed-delay:10s}",
            fixedDelayString = "${framey.archive.image-cleanup.fixed-delay:10s}"
    )
    public void cleanUp() {
        final String traceId = "archive-cleanup-" + UUID.randomUUID().toString().substring(0, 8);
        try (var ignored = MDC.putCloseable("traceId", traceId)) {
            try {
                cleaner.clean(maxPerRun);
            } catch (RuntimeException e) {
                log.error("보관함 파일 정리 실행 실패", e);
            }
        }
    }
}
