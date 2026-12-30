package framey.archive.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import framey.archive.support.ArchiveApiTestSupport;

class ArchiveDeleteApiIntegrationTest extends ArchiveApiTestSupport {

    private static final Instant BASE = Instant.parse("2026-12-27T00:00:00Z");

    @Test
    @DisplayName("자기 항목을 지우면 200과 안내 메시지로 응답하고 다시 지우면 404 ARCHIVE-001이다")
    void deletesOwnArchive() throws Exception {
        final long archiveId = rows.insert(memberId, 1, BASE);

        mockMvc.perform(delete("/api/v1/archives/{archiveId}", archiveId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(memberId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("보관함 항목이 삭제되었습니다."))
                .andExpect(jsonPath("$.data").doesNotExist());
        mockMvc.perform(delete("/api/v1/archives/{archiveId}", archiveId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(memberId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ARCHIVE-001"));
    }

    @Test
    @DisplayName("없는 항목을 지우면 404 ARCHIVE-001로 응답한다")
    void rejectsMissingArchive() throws Exception {
        mockMvc.perform(delete("/api/v1/archives/{archiveId}", Long.MAX_VALUE)
                        .header(HttpHeaders.AUTHORIZATION, bearer(memberId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ARCHIVE-001"));
    }

    @Test
    @DisplayName("다른 회원의 항목을 지우면 404 ARCHIVE-001로 응답하고 항목은 남는다")
    void hidesOtherMembersArchive() throws Exception {
        final long othersArchive = rows.insert(otherMemberId, 1, BASE);

        mockMvc.perform(delete("/api/v1/archives/{archiveId}", othersArchive)
                        .header(HttpHeaders.AUTHORIZATION, bearer(memberId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ARCHIVE-001"));
        assertThat(rows.count(otherMemberId)).isOne();
    }

    @Test
    @DisplayName("토큰 없이 지우면 401, 비회원이면 403 AUTH-004로 거부한다")
    void rejectsUnauthenticated() throws Exception {
        final long archiveId = rows.insert(memberId, 1, BASE);

        mockMvc.perform(delete("/api/v1/archives/{archiveId}", archiveId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/archives/{archiveId}", archiveId)
                        .header(HttpHeaders.AUTHORIZATION, visitorBearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH-004"));
    }
}
