package framey.security.infrastructure.key;

import framey.security.domain.exception.AuthErrorCode;
import framey.web.response.ErrorCode;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class RsaKeys {

    private static final String ALGORITHM = "RSA";
    private static final int MIN_RSA_BITS = 2048;

    public static RSAPublicKey publicKey(final String value) {
        return read(value, "PUBLIC KEY", AuthErrorCode.RSA_PUBLIC_KEY_INVALID,
                (factory, bytes) -> (RSAPublicKey)factory.generatePublic(new X509EncodedKeySpec(bytes)));
    }

    public static RSAPrivateKey privateKey(final String value) {
        return read(value, "PRIVATE KEY", AuthErrorCode.RSA_PRIVATE_KEY_INVALID,
                (factory, bytes) -> (RSAPrivateKey)factory.generatePrivate(new PKCS8EncodedKeySpec(bytes)));
    }

    private static <T extends RSAKey> T read(
            final String value,
            final String label,
            final ErrorCode invalidKey,
            final KeyReader<T> reader
    ) {
        try {
            final T key = reader.read(KeyFactory.getInstance(ALGORITHM), decode(value, label));
            if (key.getModulus().bitLength() < MIN_RSA_BITS) {
                throw new IllegalStateException(invalidKey.getMessage());
            }
            return key;
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException(invalidKey.getMessage(), e);
        }
    }

    private static byte[] decode(final String value, final String label) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(AuthErrorCode.RSA_KEY_NOT_CONFIGURED.getMessage());
        }
        final String text = value.replace("\\r\\n", "\n").replace("\\n", "\n").strip();
        final String header = "-----BEGIN " + label + "-----";
        final String footer = "-----END " + label + "-----";

        final String body = text.startsWith(header) && text.endsWith(footer)
                ? text.substring(header.length(), text.length() - footer.length())
                : text;

        return Base64.getDecoder().decode(body.replaceAll("\\s+", ""));
    }

    @FunctionalInterface
    private interface KeyReader<T> {
        T read(KeyFactory factory, byte[] bytes) throws GeneralSecurityException;
    }
}
