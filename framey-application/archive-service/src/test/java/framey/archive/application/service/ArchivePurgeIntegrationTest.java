package framey.archive.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import framey.archive.application.dto.PurgeMemberArchivesCommand;
import framey.archive.application.dto.PurgeResult;
import framey.archive.support.ArchiveApiTestSupport;
import framey.web.exception.BusinessException;
import framey.web.exception.CommonErrorCode;

class ArchivePurgeIntegrationTest extends ArchiveApiTestSupport {

    private static final Instant BASE = Instant.parse("2026-12-27T00:00:00Z");

    @Autowired
    private ArchivePurgeService purgeService;

    private final List<UUID> eventIds = new ArrayList<>();

    @AfterEach
    void tearDown() {
        eventIds.forEach(id -> jdbc.update("DELETE FROM archive_processed_event WHERE event_id = ?", id));
    }

    @Test
    @DisplayName("회원의 항목과 파일을 모두 지우고 다른 회원의 항목은 남긴다")
    void purgesOnlyTargetMember() {
        rows.fill(memberId, 1, 5, BASE);
        rows.fill(otherMemberId, 1, 2, BASE);

        final PurgeResult result = purgeService.purge(command(memberId));

        assertThat(result).isEqualTo(new PurgeResult(false, 5));
        assertThat(rows.count(memberId)).isZero();
        assertThat(rows.count(otherMemberId)).isEqualTo(2);
        verify(storage).deleteByPrefix("archives/" + memberId + "/");
        verify(storage).deleteByPrefix("uploads/" + memberId + "/");
    }

    @Test
    @DisplayName("같은 이벤트를 두 번 받으면 두 번째는 DB를 건드리지 않는다")
    void skipsDuplicateEvent() {
        rows.fill(memberId, 1, 2, BASE);
        final PurgeMemberArchivesCommand command = command(memberId);
        purgeService.purge(command);
        rows.insert(memberId, 1, BASE);

        final PurgeResult duplicate = purgeService.purge(command);

        assertThat(duplicate).isEqualTo(new PurgeResult(true, 0));
        assertThat(rows.count(memberId)).isOne();
        assertThat(processedCount(command.eventId())).isOne();
    }

    @Test
    @DisplayName("S3 삭제가 실패하면 DB 항목과 처리 기록을 남기지 않아 다시 처리할 수 있다")
    void keepsRowsWhenStorageFails() {
        rows.fill(memberId, 1, 3, BASE);
        final PurgeMemberArchivesCommand command = command(memberId);
        doThrow(new BusinessException(CommonErrorCode.SERVICE_UNAVAILABLE))
                .when(storage).deleteByPrefix("archives/" + memberId + "/");

        assertThatThrownBy(() -> purgeService.purge(command)).isInstanceOf(BusinessException.class);

        assertThat(rows.count(memberId)).isEqualTo(3);
        assertThat(processedCount(command.eventId())).isZero();
    }

    @Test
    @DisplayName("보관함이 비어 있는 회원도 오류 없이 처리하고 처리 기록을 남긴다")
    void purgesMemberWithoutArchives() {
        final PurgeMemberArchivesCommand command = command(memberId);

        final PurgeResult result = purgeService.purge(command);

        assertThat(result).isEqualTo(new PurgeResult(false, 0));
        assertThat(processedCount(command.eventId())).isOne();
    }

    private PurgeMemberArchivesCommand command(final long targetMemberId) {
        final UUID eventId = UUID.randomUUID();
        eventIds.add(eventId);
        return new PurgeMemberArchivesCommand(eventId, "member.purged", targetMemberId);
    }

    private int processedCount(final UUID eventId) {
        return jdbc.queryForObject("SELECT count(*) FROM archive_processed_event WHERE event_id = ?", Integer.class,
                eventId);
    }
}
