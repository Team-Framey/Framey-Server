package framey.archive.presentation;

import static framey.web.response.ApiResponse.success;
import static framey.web.response.ApiResponse.successWithData;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import framey.archive.application.dto.GetArchivePageCommand;
import framey.archive.application.dto.SaveArchiveResult;
import framey.archive.application.dto.SaveOutcome;
import framey.archive.application.service.ArchiveDeleteService;
import framey.archive.application.service.ArchiveQueryService;
import framey.archive.application.service.ArchiveSaveService;
import framey.archive.application.service.ArchiveUploadService;
import framey.archive.presentation.dto.request.CreateUploadUrlRequest;
import framey.archive.presentation.dto.request.SaveArchiveRequest;
import framey.archive.presentation.dto.response.ArchiveDetailResponse;
import framey.archive.presentation.dto.response.ArchivePageResponse;
import framey.archive.presentation.dto.response.SaveArchiveResponse;
import framey.archive.presentation.dto.response.UploadUrlResponse;
import framey.security.presentation.AuthUser;
import framey.web.response.ApiResponse;
import framey.web.response.SuccessCode;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/archives")
@RequiredArgsConstructor
public class ArchiveController implements ArchiveApiDocs {

    private final ArchiveQueryService queryService;
    private final ArchiveUploadService uploadService;
    private final ArchiveSaveService saveService;
    private final ArchiveDeleteService deleteService;

    @Override
    @GetMapping
    public ResponseEntity<ApiResponse<ArchivePageResponse>> getArchives(
            @AuthUser final Long memberId,
            @RequestParam(name = "cursor", required = false) final String cursor,
            @RequestParam(name = "size", defaultValue = "20") final int size
    ) {
        final var result = queryService.getPage(new GetArchivePageCommand(memberId, cursor, size));
        return ResponseEntity.ok(successWithData(SuccessCode.OK, ArchivePageResponse.from(result)));
    }

    @Override
    @GetMapping("/{archiveId}")
    public ResponseEntity<ApiResponse<ArchiveDetailResponse>> getArchive(
            @AuthUser final Long memberId,
            @PathVariable("archiveId") final Long archiveId
    ) {
        final var result = queryService.getDetail(memberId, archiveId);
        return ResponseEntity.ok(successWithData(SuccessCode.OK, ArchiveDetailResponse.from(result)));
    }

    @Override
    @PostMapping("/upload-urls")
    public ResponseEntity<ApiResponse<UploadUrlResponse>> createUploadUrls(
            @AuthUser final Long memberId,
            @Valid @RequestBody final CreateUploadUrlRequest request
    ) {
        final var result = uploadService.createUploadUrls(request.toCommand(memberId));
        return ResponseEntity.ok(successWithData(SuccessCode.OK, UploadUrlResponse.from(result)));
    }

    @Override
    @PutMapping("/works/{workId}")
    public ResponseEntity<ApiResponse<SaveArchiveResponse>> saveArchive(
            @AuthUser final Long memberId,
            @PathVariable("workId") final UUID workId,
            @Valid @RequestBody final SaveArchiveRequest request
    ) {
        final SaveArchiveResult result = saveService.save(request.toCommand(memberId, workId));
        final SaveArchiveResponse response = SaveArchiveResponse.from(result);
        if (result.outcome() == SaveOutcome.CREATED) {
            return ResponseEntity.status(HttpStatus.CREATED).body(successWithData(SuccessCode.CREATED, response));
        }
        return ResponseEntity.ok(successWithData(SuccessCode.OK, response));
    }

    @Override
    @DeleteMapping("/{archiveId}")
    public ResponseEntity<ApiResponse<Void>> deleteArchive(
            @AuthUser final Long memberId,
            @PathVariable("archiveId") final Long archiveId
    ) {
        deleteService.delete(memberId, archiveId);
        return ResponseEntity.ok(success(SuccessCode.DELETED));
    }
}
