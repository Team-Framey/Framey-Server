package framey.member.config.properties;

import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.Assert;

@Getter
@ConfigurationProperties(prefix = "framey.auth.signing")
public final class JwtSigningProperties {

    private final String privateKey;

    public JwtSigningProperties(final String privateKey) {
        Assert.hasText(privateKey, "framey.auth.signing.private-key is required");
        this.privateKey = privateKey;
    }
}
