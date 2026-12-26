package framey.archive.presentation.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import framey.archive.application.dto.ImageFile;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "업로드할 파일 정보. S3에 올릴 때 같은 Content-Type·Content-Length를 보내야 한다")
public record ImageFileRequest(
        @Schema(description = "image/jpeg 또는 image/png", example = "image/jpeg") @NotBlank String contentType,
        @Schema(description = "바이트 크기(이미지 10MB, 썸네일 1MB 이하)", example = "524288") @NotNull @Positive
        Long contentLength
) {

    public ImageFile toImageFile() {
        return new ImageFile(contentType, contentLength);
    }
}
