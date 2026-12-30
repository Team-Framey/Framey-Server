package framey.member.infrastructure.security;

import framey.member.application.dto.session.IssuedMemberToken;
import framey.member.application.port.out.token.ReissueResponseCipher;
import framey.web.exception.CommonErrorCode;
import org.springframework.stereotype.Component;

import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

@Component
public class AesReissueResponseCipher implements ReissueResponseCipher {

    private static final String CIPHER_ALGORITHM = "AES/GCM/NoPadding";
    private static final String KEY_ALGORITHM = "AES";
    private static final String MAC_ALGORITHM = "HmacSHA256";
    private static final String KEY_CONTEXT = "framey:reissue-response:v1";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int MIN_ENCRYPTED_BYTES = IV_BYTES + TAG_BITS / Byte.SIZE;

    private final SecureRandom random = new SecureRandom();

    // 저장 형식: Base64(IV + 암호문 + 인증 태그)
    @Override
    public String encrypt(final IssuedMemberToken token, final String refreshSecret, final UUID requestId) {
        final byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);

        try {
            final byte[] response = ReissueResponseSerializer.serialize(token).getBytes(StandardCharsets.UTF_8);
            final byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, refreshSecret, requestId, iv).doFinal(response);

            final byte[] payload = ByteBuffer.allocate(iv.length + encrypted.length)
                    .put(iv)
                    .put(encrypted)
                    .array();

            return Base64.getEncoder().encodeToString(payload);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(CommonErrorCode.INTERNAL_SERVER_ERROR.getMessage(), e);
        }
    }

    @Override
    public IssuedMemberToken decrypt(final String encryptedResponse, final String refreshSecret, final UUID requestId) {
        try {
            final ByteBuffer buffer = ByteBuffer.wrap(Base64.getDecoder().decode(encryptedResponse));

            if (buffer.remaining() <= MIN_ENCRYPTED_BYTES) {
                throw new IllegalStateException(CommonErrorCode.INTERNAL_SERVER_ERROR.getMessage());
            }

            final byte[] iv = readBytes(buffer, IV_BYTES);
            final byte[] encrypted = readBytes(buffer, buffer.remaining());
            final byte[] response = cipher(Cipher.DECRYPT_MODE, refreshSecret, requestId, iv).doFinal(encrypted);

            return ReissueResponseSerializer.deserialize(new String(response, StandardCharsets.UTF_8));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException(CommonErrorCode.INTERNAL_SERVER_ERROR.getMessage(), e);
        }
    }

    private static byte[] readBytes(final ByteBuffer buffer, final int length) {
        final byte[] bytes = new byte[length];
        buffer.get(bytes);

        return bytes;
    }

    // 요청 ID를 인증 데이터로 묶어 다른 요청의 복호화 차단
    private Cipher cipher(
            final int mode,
            final String refreshSecret,
            final UUID requestId,
            final byte[] iv
    ) throws GeneralSecurityException {
        final Cipher cipher = Cipher.getInstance(CIPHER_ALGORITHM);
        cipher.init(mode, deriveKey(refreshSecret), new GCMParameterSpec(TAG_BITS, iv));
        cipher.updateAAD(requestId.toString().getBytes(StandardCharsets.UTF_8));

        return cipher;
    }

    // Refresh Token 난수 기반 암호화 키 생성
    private SecretKey deriveKey(final String refreshSecret) throws GeneralSecurityException {
        final Mac mac = Mac.getInstance(MAC_ALGORITHM);
        mac.init(new SecretKeySpec(refreshSecret.getBytes(StandardCharsets.UTF_8), MAC_ALGORITHM));

        return new SecretKeySpec(mac.doFinal(KEY_CONTEXT.getBytes(StandardCharsets.UTF_8)), KEY_ALGORITHM);
    }
}
