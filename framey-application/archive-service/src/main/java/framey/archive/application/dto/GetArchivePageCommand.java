package framey.archive.application.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record GetArchivePageCommand(
        @NotNull @Positive Long memberId,
        String cursor,
        @Min(1) @Max(50) int size
) {
}
