package framey.archive.application.dto;

import java.time.Instant;

public record PresignedUrl(String url, Instant expiresAt) {
}
