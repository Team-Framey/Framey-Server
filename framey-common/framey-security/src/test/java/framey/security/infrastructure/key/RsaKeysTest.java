package framey.security.infrastructure.key;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

import org.junit.jupiter.api.Test;

import framey.security.domain.exception.AuthErrorCode;

class RsaKeysTest {

    @Test
    void readsBase64AndEscapedPem() throws NoSuchAlgorithmException {
        final KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        final KeyPair pair = generator.generateKeyPair();
        final String publicKey = Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
        final String privateKey = Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded());
        final String pem = "-----BEGIN PRIVATE KEY-----\\n" + privateKey + "\\n-----END PRIVATE KEY-----";

        assertThat(RsaKeys.publicKey(publicKey).getEncoded()).isEqualTo(pair.getPublic().getEncoded());
        assertThat(RsaKeys.privateKey(pem).getEncoded()).isEqualTo(pair.getPrivate().getEncoded());
    }

    @Test
    void distinguishesMissingAndInvalidKeys() {
        assertThatThrownBy(() -> RsaKeys.publicKey(" "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(AuthErrorCode.RSA_KEY_NOT_CONFIGURED.getMessage());

        assertThatThrownBy(() -> RsaKeys.privateKey("bad"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(AuthErrorCode.RSA_PRIVATE_KEY_INVALID.getMessage());
    }
}
