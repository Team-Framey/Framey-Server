package framey.member.presentation.external.dto.response;

import framey.member.application.dto.session.IssuedVisitorToken;

public record VisitorTokenResponse(
        String visitorToken,
        long visitorTokenExpiresIn
) {

    public static VisitorTokenResponse from(final IssuedVisitorToken token) {
        return new VisitorTokenResponse(
                token.value(),
                token.idleTimeout().toSeconds()
        );
    }

}
