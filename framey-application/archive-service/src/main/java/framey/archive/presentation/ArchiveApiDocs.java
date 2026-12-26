package framey.archive.presentation;

import org.springframework.http.ResponseEntity;

import framey.archive.domain.exception.ArchiveErrorCode;
import framey.archive.presentation.dto.response.ArchiveDetailResponse;
import framey.archive.presentation.dto.response.ArchivePageResponse;
import framey.security.domain.exception.AuthErrorCode;
import framey.web.exception.CommonErrorCode;
import framey.web.response.ApiResponse;
import framey.web.swagger.annotation.ApiErrorCodeExample;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Archive", description = "콜라주 보관함 API (회원 전용)")
public interface ArchiveApiDocs {

    @Operation(summary = "보관함 목록", description = "최신 저장 순으로 조회한다. 썸네일 주소는 urlExpiresAt에 만료된다.")
    @ApiErrorCodeExample(value = CommonErrorCode.class,
            include = {"INVALID_REQUEST_PARAMETER", "AUTHENTICATION_REQUIRED", "SERVICE_UNAVAILABLE"})
    @ApiErrorCodeExample(value = AuthErrorCode.class, include = "MEMBER_REQUIRED")
    ResponseEntity<ApiResponse<ArchivePageResponse>> getArchives(
            Long memberId,
            @Parameter(description = "이전 응답의 nextCursor. 첫 페이지는 생략") String cursor,
            @Parameter(description = "페이지 크기(1~50)", example = "20") int size
    );

    @Operation(summary = "보관함 상세", description = "원본 이미지 주소를 준다. 다른 회원의 항목은 404로 응답한다.")
    @ApiErrorCodeExample(value = ArchiveErrorCode.class, include = "ARCHIVE_NOT_FOUND")
    @ApiErrorCodeExample(value = CommonErrorCode.class,
            include = {"INVALID_REQUEST_PARAMETER", "AUTHENTICATION_REQUIRED", "SERVICE_UNAVAILABLE"})
    @ApiErrorCodeExample(value = AuthErrorCode.class, include = "MEMBER_REQUIRED")
    ResponseEntity<ApiResponse<ArchiveDetailResponse>> getArchive(
            Long memberId,
            @Parameter(description = "보관함 항목 ID", example = "1", required = true) Long archiveId
    );
}
