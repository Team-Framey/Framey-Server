package framey.archive.application.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CreateUploadUrlCommand(
        @NotNull @Positive Long memberId,
        @NotNull UUID workId,
        @NotNull ImageFile image,
        @NotNull ImageFile thumbnail
) {
}
