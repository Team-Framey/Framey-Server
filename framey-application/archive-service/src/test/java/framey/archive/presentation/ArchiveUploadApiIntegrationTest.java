package framey.archive.presentation;

import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import framey.archive.application.dto.ImageFile;
import framey.archive.application.dto.PresignedUrl;
import framey.archive.support.ArchiveApiTestSupport;

class ArchiveUploadApiIntegrationTest extends ArchiveApiTestSupport {

    private static final Instant BASE = Instant.parse("2026-12-27T00:00:00Z");

    @BeforeEach
    void setUp() {
        when(storage.createUploadUrl(anyString(), any(ImageFile.class))).thenAnswer(invocation ->
                new PresignedUrl("https://s3.test/" + invocation.getArgument(0), URL_EXPIRES_AT));
    }

    @Test
    @DisplayName("업로드 주소 발급은 업로드 ID와 주소 2개, 만료 시각을 돌려준다")
    void issuesUploadUrls() throws Exception {
        mockMvc.perform(uploadUrls(UUID.randomUUID(), "image/jpeg", 2048).header(HttpHeaders.AUTHORIZATION,
                        bearer(memberId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.uploadId").isString())
                .andExpect(jsonPath("$.data.imageUploadUrl").value(startsWith("https://s3.test/uploads/" + memberId)))
                .andExpect(jsonPath("$.data.thumbnailUploadUrl").value(startsWith("https://s3.test/uploads/")))
                .andExpect(jsonPath("$.data.expiresAt").value("2030-01-01T00:00:00Z"));
    }

    @Test
    @DisplayName("업로드 주소 발급에서 형식이 맞지 않는 이미지는 400 ARCHIVE-004로 거부한다")
    void rejectsInvalidImageOnUploadUrls() throws Exception {
        mockMvc.perform(uploadUrls(UUID.randomUUID(), "image/gif", 2048).header(HttpHeaders.AUTHORIZATION,
                        bearer(memberId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ARCHIVE-004"));
    }

    @Test
    @DisplayName("업로드 주소 발급 요청에 필수값이 없으면 400 CM-005로 거부한다")
    void rejectsMissingFieldsOnUploadUrls() throws Exception {
        mockMvc.perform(post("/api/v1/archives/upload-urls").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"image\":{\"contentType\":\"image/jpeg\",\"contentLength\":1}}")
                        .header(HttpHeaders.AUTHORIZATION, bearer(memberId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CM-005"));
    }

    @Test
    @DisplayName("1분에 10번을 넘게 주소를 요청하면 429 CM-008과 Retry-After로 거부하고 다른 회원은 영향이 없다")
    void limitsUploadUrlsPerMember() throws Exception {
        for (int i = 0; i < 10; i++) {
            mockMvc.perform(uploadUrls(UUID.randomUUID(), "image/jpeg", 2048)
                    .header(HttpHeaders.AUTHORIZATION, bearer(memberId))).andExpect(status().isOk());
        }

        mockMvc.perform(uploadUrls(UUID.randomUUID(), "image/jpeg", 2048)
                        .header(HttpHeaders.AUTHORIZATION, bearer(memberId)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.code").value("CM-008"));
        mockMvc.perform(uploadUrls(UUID.randomUUID(), "image/jpeg", 2048)
                .header(HttpHeaders.AUTHORIZATION, bearer(otherMemberId))).andExpect(status().isOk());
    }

    @Test
    @DisplayName("보관함이 가득 찬 상태의 새 작업은 업로드 주소 발급 단계에서 409 ARCHIVE-002로 알린다")
    void rejectsFullOnUploadUrls() throws Exception {
        rows.fill(memberId, 1, 100, BASE);

        mockMvc.perform(uploadUrls(UUID.randomUUID(), "image/jpeg", 2048).header(HttpHeaders.AUTHORIZATION,
                        bearer(memberId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ARCHIVE-002"));
    }

    @Test
    @DisplayName("토큰 없이 업로드 주소를 요청하면 401, 비회원이면 403 AUTH-004로 거부한다")
    void rejectsUnauthenticatedUploadUrls() throws Exception {
        mockMvc.perform(uploadUrls(UUID.randomUUID(), "image/jpeg", 2048))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(uploadUrls(UUID.randomUUID(), "image/jpeg", 2048)
                        .header(HttpHeaders.AUTHORIZATION, visitorBearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH-004"));
    }

    private static MockHttpServletRequestBuilder uploadUrls(final UUID workId, final String imageType,
            final long imageLength) {
        return post("/api/v1/archives/upload-urls").contentType(MediaType.APPLICATION_JSON).content("""
                {"workId":"%s","image":{"contentType":"%s","contentLength":%d},
                 "thumbnail":{"contentType":"image/png","contentLength":512}}
                """.formatted(workId, imageType, imageLength));
    }
}
