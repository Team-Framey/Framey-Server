package framey.archive.presentation;

import java.util.UUID;

import org.springframework.http.ResponseEntity;

import framey.archive.domain.exception.ArchiveErrorCode;
import framey.archive.presentation.dto.request.CreateUploadUrlRequest;
import framey.archive.presentation.dto.request.SaveArchiveRequest;
import framey.archive.presentation.dto.response.ArchiveDetailResponse;
import framey.archive.presentation.dto.response.ArchivePageResponse;
import framey.archive.presentation.dto.response.SaveArchiveResponse;
import framey.archive.presentation.dto.response.UploadUrlResponse;
import framey.security.domain.exception.AuthErrorCode;
import framey.web.exception.CommonErrorCode;
import framey.web.response.SuccessResponse;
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
    ResponseEntity<SuccessResponse<ArchivePageResponse>> getArchives(
            Long memberId,
            @Parameter(description = "이전 응답의 nextCursor. 첫 페이지는 생략") String cursor,
            @Parameter(description = "페이지 크기(1~50)", example = "20") int size
    );

    @Operation(summary = "보관함 상세", description = "원본 이미지 주소를 준다. 다른 회원의 항목은 404로 응답한다.")
    @ApiErrorCodeExample(value = ArchiveErrorCode.class, include = "ARCHIVE_NOT_FOUND")
    @ApiErrorCodeExample(value = CommonErrorCode.class,
            include = {"INVALID_REQUEST_PARAMETER", "AUTHENTICATION_REQUIRED", "SERVICE_UNAVAILABLE"})
    @ApiErrorCodeExample(value = AuthErrorCode.class, include = "MEMBER_REQUIRED")
    ResponseEntity<SuccessResponse<ArchiveDetailResponse>> getArchive(
            Long memberId,
            @Parameter(description = "보관함 항목 ID", example = "1", required = true) Long archiveId
    );

    @Operation(summary = "업로드 주소 발급", description = """
            이미지·썸네일을 S3 임시 경로에 올릴 PUT 주소(10분)를 발급한다. 올릴 때 신고한 Content-Type과 \
            Content-Length를 그대로 보내야 한다. 새 작업인데 보관함이 가득 찼으면 업로드 전에 409로 알린다. \
            회원당 1분에 10번, 하루에 100번까지 발급하고 넘으면 429와 Retry-After로 알린다.""")
    @ApiErrorCodeExample(value = ArchiveErrorCode.class, include = {"ARCHIVE_FULL", "INVALID_IMAGE"})
    @ApiErrorCodeExample(value = CommonErrorCode.class,
            include = {"INVALID_REQUEST_PARAMETER", "AUTHENTICATION_REQUIRED", "TOO_MANY_REQUESTS",
                    "SERVICE_UNAVAILABLE"})
    @ApiErrorCodeExample(value = AuthErrorCode.class, include = "MEMBER_REQUIRED")
    ResponseEntity<SuccessResponse<UploadUrlResponse>> createUploadUrls(Long memberId, CreateUploadUrlRequest request);

    @Operation(summary = "보관함 저장·교체", description = """
            업로드한 파일을 보관함에 저장한다. 새 작업은 201, 같은 작업의 교체는 200이다. \
            같은 uploadId로 다시 요청하거나 더 늦게 발급된 업로드가 이미 저장돼 있으면 200과 현재 저장된 결과를 준다.""")
    @ApiErrorCodeExample(value = ArchiveErrorCode.class,
            include = {"ARCHIVE_FULL", "UPLOADED_IMAGE_NOT_FOUND", "INVALID_IMAGE", "ARCHIVE_SAVE_CONFLICT"})
    @ApiErrorCodeExample(value = CommonErrorCode.class,
            include = {"INVALID_REQUEST_PARAMETER", "AUTHENTICATION_REQUIRED", "SERVICE_UNAVAILABLE"})
    @ApiErrorCodeExample(value = AuthErrorCode.class, include = "MEMBER_REQUIRED")
    ResponseEntity<SuccessResponse<SaveArchiveResponse>> saveArchive(
            Long memberId,
            @Parameter(description = "작업 ID", required = true) UUID workId,
            SaveArchiveRequest request
    );

    @Operation(summary = "보관함 삭제", description = """
            항목을 지우고 그 칸을 다시 쓸 수 있게 한다. 복구는 없다. 없거나 이미 지웠거나 다른 회원의 항목이면 404다.""")
    @ApiErrorCodeExample(value = ArchiveErrorCode.class, include = "ARCHIVE_NOT_FOUND")
    @ApiErrorCodeExample(value = CommonErrorCode.class,
            include = {"INVALID_REQUEST_PARAMETER", "AUTHENTICATION_REQUIRED", "SERVICE_UNAVAILABLE"})
    @ApiErrorCodeExample(value = AuthErrorCode.class, include = "MEMBER_REQUIRED")
    ResponseEntity<SuccessResponse<Void>> deleteArchive(
            Long memberId,
            @Parameter(description = "보관함 항목 ID", example = "1", required = true) Long archiveId
    );
}
