package framey.member.application.port.out.token;

import framey.member.application.dto.session.IssuedMemberToken;

import java.util.UUID;

public interface ReissueResponseCipher {

    String encrypt(IssuedMemberToken token, String refreshSecret, UUID requestId);

    IssuedMemberToken decrypt(String encryptedResponse, String refreshSecret, UUID requestId);
}
