package framey.archive.presentation;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import framey.archive.support.ArchiveApiTestSupport;

class ArchiveQueryApiIntegrationTest extends ArchiveApiTestSupport {

    private static final Instant BASE = Instant.parse("2026-12-27T00:00:00Z");

    @Test
    @DisplayName("토큰 없이 목록을 요청하면 401로 거부한다")
    void rejectsAnonymous() throws Exception {
        mockMvc.perform(get("/api/v1/archives"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("CM-006"));
    }

    @Test
    @DisplayName("유효한 비회원 토큰으로 요청하면 403 AUTH-004로 거부한다")
    void rejectsVisitor() throws Exception {
        mockMvc.perform(get("/api/v1/archives").header(HttpHeaders.AUTHORIZATION, visitorBearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH-004"));
    }

    @Test
    @DisplayName("목록은 최신순 항목, 다음 커서, 썸네일 주소와 만료 시각을 돌려준다")
    void listsArchives() throws Exception {
        rows.insert(memberId, 1, BASE);
        final long second = rows.insert(memberId, 2, BASE.plusSeconds(1));
        final long third = rows.insert(memberId, 3, BASE.plusSeconds(2));

        mockMvc.perform(get("/api/v1/archives").param("size", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearer(memberId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SC-001"))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].archiveId").value(third))
                .andExpect(jsonPath("$.data.items[0].themeName").value("Theme 3"))
                .andExpect(jsonPath("$.data.items[0].savedAt").value("2026-12-27T00:00:02Z"))
                .andExpect(jsonPath("$.data.items[0].thumbnailUrl").value(containsString("/thumbnail")))
                .andExpect(jsonPath("$.data.items[0].imageUrl").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].thumbnailKey").doesNotExist())
                .andExpect(jsonPath("$.data.items[1].archiveId").value(second))
                .andExpect(jsonPath("$.data.hasNext").value(true))
                .andExpect(jsonPath("$.data.nextCursor").isString())
                .andExpect(jsonPath("$.data.urlExpiresAt").value("2030-01-01T00:00:00Z"));
    }

    @Test
    @DisplayName("빈 보관함은 빈 목록과 다음 페이지 없음으로 응답한다")
    void listsEmptyArchive() throws Exception {
        mockMvc.perform(get("/api/v1/archives").header(HttpHeaders.AUTHORIZATION, bearer(memberId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0))
                .andExpect(jsonPath("$.data.hasNext").value(false))
                .andExpect(jsonPath("$.data.nextCursor").value(nullValue()))
                .andExpect(jsonPath("$.data.urlExpiresAt").value(nullValue()));
    }

    @Test
    @DisplayName("size가 허용 범위를 벗어나면 400 CM-005로 거부한다")
    void rejectsInvalidSize() throws Exception {
        for (final String size : new String[] {"0", "51", "abc"}) {
            mockMvc.perform(get("/api/v1/archives").param("size", size)
                            .header(HttpHeaders.AUTHORIZATION, bearer(memberId)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("CM-005"));
        }
    }

    @Test
    @DisplayName("깨진 커서는 400 CM-005로 거부한다")
    void rejectsBrokenCursor() throws Exception {
        mockMvc.perform(get("/api/v1/archives").param("cursor", "broken!")
                        .header(HttpHeaders.AUTHORIZATION, bearer(memberId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CM-005"));
    }

    @Test
    @DisplayName("상세는 원본 이미지 주소와 만료 시각을 돌려준다")
    void showsDetail() throws Exception {
        final long archiveId = rows.insert(memberId, 1, BASE);

        mockMvc.perform(get("/api/v1/archives/{archiveId}", archiveId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(memberId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.archiveId").value(archiveId))
                .andExpect(jsonPath("$.data.themeName").value("Theme 1"))
                .andExpect(jsonPath("$.data.savedAt").value("2026-12-27T00:00:00Z"))
                .andExpect(jsonPath("$.data.imageUrl").value(containsString("/image")))
                .andExpect(jsonPath("$.data.thumbnailUrl").doesNotExist())
                .andExpect(jsonPath("$.data.urlExpiresAt").value("2030-01-01T00:00:00Z"));
    }

    @Test
    @DisplayName("다른 회원의 항목 상세는 존재를 드러내지 않고 404 ARCHIVE-001로 응답한다")
    void hidesOtherMembersArchive() throws Exception {
        final long othersArchive = rows.insert(otherMemberId, 1, BASE);

        mockMvc.perform(get("/api/v1/archives/{archiveId}", othersArchive)
                        .header(HttpHeaders.AUTHORIZATION, bearer(memberId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ARCHIVE-001"));
    }

    @Test
    @DisplayName("OpenAPI 문서에 목록·상세 API와 오류 예시가 나온다")
    void documentsApis() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("\"/api/v1/archives\"")))
                .andExpect(content().string(containsString("\"/api/v1/archives/{archiveId}\"")))
                .andExpect(content().string(containsString("ARCHIVE-001")))
                .andExpect(content().string(containsString("AUTH-004")))
                .andExpect(content().string(containsString("CM-005")));
    }
}
