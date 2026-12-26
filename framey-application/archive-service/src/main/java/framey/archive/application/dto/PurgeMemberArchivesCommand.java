package framey.archive.application.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record PurgeMemberArchivesCommand(
        @NotNull UUID eventId,
        @NotBlank String eventType,
        @NotNull @Positive Long memberId
) {
}
