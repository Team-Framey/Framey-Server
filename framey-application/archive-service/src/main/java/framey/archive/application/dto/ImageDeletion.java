package framey.archive.application.dto;

import java.util.UUID;

/**
 * attempts는 이번 시도를 포함한 횟수다.
 */
public record ImageDeletion(Long deletionId, Long memberId, UUID workId, ArchiveImageKeys keys, int attempts) {
}
