package framey.archive.application.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record SaveArchiveCommand(
        @NotNull @Positive Long memberId,
        @NotNull UUID workId,
        @NotBlank String uploadId,
        @NotNull @Positive Long themeId,
        @NotBlank @Size(max = 80) @Pattern(regexp = "[^\\x00]*") String themeName
) {
}
