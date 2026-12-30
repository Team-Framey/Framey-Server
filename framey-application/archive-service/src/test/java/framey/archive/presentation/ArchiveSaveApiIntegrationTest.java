package framey.archive.presentation;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import framey.archive.application.dto.ImageFile;
import framey.archive.application.dto.UploadId;
import framey.archive.support.ArchiveApiTestSupport;

class ArchiveSaveApiIntegrationTest extends ArchiveApiTestSupport {

    private static final Instant BASE = Instant.parse("2026-12-27T00:00:00Z");

    @BeforeEach
    void setUp() {
        when(storage.find(anyString())).thenAnswer(invocation -> Optional.of(
                ((String) invocation.getArgument(0)).endsWith("image")
                        ? new ImageFile("image/jpeg", 2048) : new ImageFile("image/png", 512)));
    }

    @Test
    @DisplayName("새 작업 저장은 201, 같은 작업 교체는 200으로 응답한다")
    void createsThenReplaces() throws Exception {
        final UUID workId = UUID.randomUUID();

        mockMvc.perform(save(workId, UploadId.issue(BASE.plusSeconds(1)).value(), "Simple")
                        .header(HttpHeaders.AUTHORIZATION, bearer(memberId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.archiveId").isNumber())
                .andExpect(jsonPath("$.data.savedAt").value("2026-12-27T00:00:01Z"));

        mockMvc.perform(save(workId, UploadId.issue(BASE.plusSeconds(2)).value(), "Simple")
                        .header(HttpHeaders.AUTHORIZATION, bearer(memberId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.savedAt").value("2026-12-27T00:00:02Z"));
    }

    @Test
    @DisplayName("저장 요청 값이 잘못되면 400으로 거부한다")
    void rejectsInvalidSaveRequest() throws Exception {
        final String uploadId = UploadId.issue(BASE).value();
        mockMvc.perform(save(UUID.randomUUID(), uploadId, " ").header(HttpHeaders.AUTHORIZATION, bearer(memberId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CM-005"));
        mockMvc.perform(save(UUID.randomUUID(), uploadId, "x".repeat(81))
                        .header(HttpHeaders.AUTHORIZATION, bearer(memberId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CM-005"));
        mockMvc.perform(save(UUID.randomUUID(), uploadId, "a\\u0000b")
                        .header(HttpHeaders.AUTHORIZATION, bearer(memberId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CM-005"))
                .andExpect(jsonPath("$.errors[0].field").value("themeName"))
                .andExpect(jsonPath("$.errors[0].reason").value("사용할 수 없는 문자가 있습니다."));
        mockMvc.perform(save(UUID.randomUUID(), "broken", "Simple").header(HttpHeaders.AUTHORIZATION,
                        bearer(memberId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CM-005"));
        mockMvc.perform(put("/api/v1/archives/works/not-a-uuid").contentType(MediaType.APPLICATION_JSON)
                        .content(saveBody(uploadId, "Simple"))
                        .header(HttpHeaders.AUTHORIZATION, bearer(memberId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CM-005"));
    }

    @Test
    @DisplayName("올라온 파일이 없으면 400 ARCHIVE-003으로 거부한다")
    void rejectsMissingUpload() throws Exception {
        when(storage.find(anyString())).thenReturn(Optional.empty());

        mockMvc.perform(save(UUID.randomUUID(), UploadId.issue(BASE).value(), "Simple")
                        .header(HttpHeaders.AUTHORIZATION, bearer(memberId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ARCHIVE-003"));
    }

    @Test
    @DisplayName("보관함이 가득 찬 상태의 새 작업 저장은 409 ARCHIVE-002로 거부한다")
    void rejectsFullOnSave() throws Exception {
        rows.fill(memberId, 1, 100, BASE);

        mockMvc.perform(save(UUID.randomUUID(), UploadId.issue(BASE).value(), "Simple")
                        .header(HttpHeaders.AUTHORIZATION, bearer(memberId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ARCHIVE-002"));
    }

    @Test
    @DisplayName("토큰 없이 저장하면 401, 비회원이면 403 AUTH-004로 거부한다")
    void rejectsUnauthenticatedSave() throws Exception {
        final String uploadId = UploadId.issue(BASE).value();
        mockMvc.perform(save(UUID.randomUUID(), uploadId, "Simple"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(save(UUID.randomUUID(), uploadId, "Simple")
                        .header(HttpHeaders.AUTHORIZATION, visitorBearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH-004"));
    }

    private static MockHttpServletRequestBuilder save(final UUID workId, final String uploadId,
            final String themeName) {
        return put("/api/v1/archives/works/{workId}", workId).contentType(MediaType.APPLICATION_JSON)
                .content(saveBody(uploadId, themeName));
    }

    private static String saveBody(final String uploadId, final String themeName) {
        return """
                {"uploadId":"%s","themeId":1,"themeName":"%s"}
                """.formatted(uploadId, themeName);
    }
}
