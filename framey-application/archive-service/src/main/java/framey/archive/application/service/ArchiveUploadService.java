package framey.archive.application.service;

import java.time.Clock;

import jakarta.validation.Valid;

import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;

import framey.archive.application.dto.ArchiveImageKeys;
import framey.archive.application.dto.CreateUploadUrlCommand;
import framey.archive.application.dto.UploadId;
import framey.archive.application.dto.UploadUrlResult;
import framey.archive.application.port.out.ArchiveImageStorage;
import framey.archive.application.port.out.CollageArchiveRepository;
import framey.archive.application.port.out.UploadLimiter;
import framey.archive.domain.exception.ArchiveErrorCode;
import framey.web.exception.BusinessException;
import lombok.RequiredArgsConstructor;

/**
 * 주소 서명은 자격 증명 조회(EC2 Role)로 네트워크를 탈 수 있어 트랜잭션을 열지 않는다.
 * 여기서의 용량 확인은 불필요한 업로드를 줄이는 용도이고 최종 판단은 저장할 때 한다.
 */
@Service
@Validated
@RequiredArgsConstructor
public class ArchiveUploadService {

    private final CollageArchiveRepository repository;
    private final ArchiveImageStorage storage;
    private final UploadLimiter uploadLimiter;
    private final Clock clock;

    public UploadUrlResult createUploadUrls(@Valid final CreateUploadUrlCommand command) {
        ArchiveImageRules.validate(command.image(), command.thumbnail());
        uploadLimiter.acquire(command.memberId());
        if (!repository.existsByMemberIdAndWorkId(command.memberId(), command.workId())
                && repository.findSmallestEmptySlot(command.memberId()).isEmpty()) {
            throw new BusinessException(ArchiveErrorCode.ARCHIVE_FULL);
        }
        final UploadId uploadId = UploadId.issue(clock.instant());
        final ArchiveImageKeys keys = ArchiveImageKeys.upload(command.memberId(), command.workId(), uploadId);
        return UploadUrlResult.of(uploadId,
                storage.createUploadUrl(keys.image(), command.image()),
                storage.createUploadUrl(keys.thumbnail(), command.thumbnail()));
    }
}
