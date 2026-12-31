package framey.member.presentation.external.dto.request;

import jakarta.validation.constraints.NotBlank;

public record TokenReissueRequest(
        @NotBlank(message = "Refresh Token은 필수입니다.") String refreshToken
) {
}
