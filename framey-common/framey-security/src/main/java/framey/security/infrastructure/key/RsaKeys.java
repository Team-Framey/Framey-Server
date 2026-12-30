package framey.security.infrastructure.key;

import framey.security.domain.exception.AuthErrorCode;
import framey.web.response.ErrorCode;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class RsaKeys {

    private static final String ALGORITHM = "RSA";
    private static final String PUBLIC_KEY_LABEL = "PUBLIC KEY";
    private static final String PRIVATE_KEY_LABEL = "PRIVATE KEY";

    private static final int MIN_RSA_BITS = 2048;

    // 공개키 변환
    public static RSAPublicKey publicKey(final String value) {
        return read(value, PUBLIC_KEY_LABEL, AuthErrorCode.RSA_PUBLIC_KEY_INVALID, RsaKeys::readPublicKey);
    }

    // 개인키 변환
    public static RSAPrivateKey privateKey(final String value) {
        return read(value, PRIVATE_KEY_LABEL, AuthErrorCode.RSA_PRIVATE_KEY_INVALID, RsaKeys::readPrivateKey);
    }

    private static <T extends RSAKey> T read(
            final String value,
            final String label,
            final ErrorCode invalidKey,
            final KeyReader<T> reader
    ) {
        try {
            final KeyFactory factory = KeyFactory.getInstance(ALGORITHM);
            final byte[] decodedKey = decode(value, label);
            final T key = reader.read(factory, decodedKey);

            validateKeyLength(key, invalidKey);

            return key;
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException(invalidKey.getMessage(), e);
        }
    }

    private static RSAPublicKey readPublicKey(
            final KeyFactory factory,
            final byte[] bytes
    ) throws GeneralSecurityException {
        final X509EncodedKeySpec keySpec = new X509EncodedKeySpec(bytes);

        return (RSAPublicKey)factory.generatePublic(keySpec);
    }

    private static RSAPrivateKey readPrivateKey(
            final KeyFactory factory,
            final byte[] bytes
    ) throws GeneralSecurityException {
        final PKCS8EncodedKeySpec keySpec = new PKCS8EncodedKeySpec(bytes);

        return (RSAPrivateKey)factory.generatePrivate(keySpec);
    }

    private static byte[] decode(final String value, final String label) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(AuthErrorCode.RSA_KEY_NOT_CONFIGURED.getMessage());
        }

        final String text = value.replace("\\r\\n", "\n")
                .replace("\\n", "\n")
                .strip();

        final String body = removePemHeaderAndFooter(text, label);

        return Base64.getDecoder().decode(body.replaceAll("\\s+", ""));
    }

    // PEM 머리말과 꼬리말 제거
    private static String removePemHeaderAndFooter(final String text, final String label) {
        final String header = "-----BEGIN " + label + "-----";
        final String footer = "-----END " + label + "-----";

        if (text.startsWith(header) && text.endsWith(footer)) {
            return text.substring(header.length(), text.length() - footer.length());
        }

        return text;
    }

    private static void validateKeyLength(final RSAKey key, final ErrorCode invalidKey) {
        if (key.getModulus().bitLength() < MIN_RSA_BITS) {
            throw new IllegalStateException(invalidKey.getMessage());
        }
    }

    @FunctionalInterface
    private interface KeyReader<T extends RSAKey> {

        T read(KeyFactory factory, byte[] bytes) throws GeneralSecurityException;
    }
}
