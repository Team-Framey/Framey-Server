package framey.archive.presentation.dto.request;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import framey.archive.application.dto.SaveArchiveCommand;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "보관함 저장·교체 요청")
public record SaveArchiveRequest(
        @Schema(description = "업로드 주소 발급 응답의 uploadId") @NotBlank String uploadId,
        @Schema(description = "테마 ID", example = "1") @NotNull @Positive Long themeId,
        @Schema(description = "저장 당시 테마 이름(80자 이하)", example = "Simple") @NotBlank @Size(max = 80)
        @Pattern(regexp = "[^\\x00]*", message = "사용할 수 없는 문자가 있습니다.") String themeName
) {

    public SaveArchiveCommand toCommand(final Long memberId, final UUID workId) {
        return new SaveArchiveCommand(memberId, workId, uploadId, themeId, themeName);
    }
}
