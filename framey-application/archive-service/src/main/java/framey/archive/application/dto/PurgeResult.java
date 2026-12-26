package framey.archive.application.dto;

public record PurgeResult(boolean alreadyProcessed, int deletedArchives) {
}
