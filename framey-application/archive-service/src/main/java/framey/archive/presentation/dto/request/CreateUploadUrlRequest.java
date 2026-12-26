package framey.archive.presentation.dto.request;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import framey.archive.application.dto.CreateUploadUrlCommand;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "업로드 주소 발급 요청")
public record CreateUploadUrlRequest(
        @Schema(description = "앱이 만든 작업 ID. 같은 작업을 다시 저장하면 교체된다") @NotNull UUID workId,
        @Schema(description = "최종 이미지") @NotNull @Valid ImageFileRequest image,
        @Schema(description = "썸네일") @NotNull @Valid ImageFileRequest thumbnail
) {

    public CreateUploadUrlCommand toCommand(final Long memberId) {
        return new CreateUploadUrlCommand(memberId, workId, image.toImageFile(), thumbnail.toImageFile());
    }
}
