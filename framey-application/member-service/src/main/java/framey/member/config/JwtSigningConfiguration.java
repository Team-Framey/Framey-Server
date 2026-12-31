package framey.member.config;

import framey.member.config.properties.JwtSigningProperties;
import framey.security.config.AuthProperties;
import framey.security.infrastructure.key.RsaKeys;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

@Configuration(proxyBeanMethods = false)
public class JwtSigningConfiguration {

    // Access Token 서명용 RSA 키 쌍 등록
    @Bean
    public JwtEncoder jwtEncoder(final AuthProperties authProperties, final JwtSigningProperties signingProperties) {
        return NimbusJwtEncoder.withKeyPair(
                RsaKeys.publicKey(authProperties.jwt().publicKey()),
                RsaKeys.privateKey(signingProperties.getPrivateKey())
        ).build();
    }
}
