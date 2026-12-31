package framey.member.presentation.external.dto.response;

import framey.member.application.dto.session.IssuedMemberToken;

public record MemberTokenResponse(
        String accessToken,
        String refreshToken,
        long accessTokenExpiresIn
) {

    public static MemberTokenResponse from(final IssuedMemberToken token) {
        return new MemberTokenResponse(
                token.accessToken(),
                token.refreshToken(),
                token.accessTokenTtl().toSeconds()
        );
    }
}
