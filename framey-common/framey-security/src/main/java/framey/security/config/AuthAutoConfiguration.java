package framey.security.config;

import framey.security.application.port.out.session.MemberSessionValidator;
import framey.security.application.port.out.session.VisitorSessionValidator;
import framey.security.application.port.out.token.SecretProvider;
import framey.security.infrastructure.client.HttpMemberSessionValidator;
import framey.security.infrastructure.client.HttpVisitorSessionValidator;
import framey.security.domain.exception.AuthErrorCode;
import framey.security.infrastructure.key.RsaKeys;
import framey.security.infrastructure.token.SecureSecretProvider;
import framey.security.presentation.AuthFailureHandler;
import framey.security.presentation.AuthUserArgumentResolver;
import framey.security.presentation.InternalApiAuthenticationFilter;
import framey.security.presentation.BearerAuthenticationFilter;
import jakarta.servlet.DispatcherType;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.ManagementWebSecurityAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

@AutoConfiguration(before = {
        UserDetailsServiceAutoConfiguration.class,
        ServletWebSecurityAutoConfiguration.class,
        ManagementWebSecurityAutoConfiguration.class
})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableWebSecurity
@EnableConfigurationProperties({AuthProperties.class, VisitorAccessProperties.class})
public class AuthAutoConfiguration {

    private static final List<String> DEFAULT_PUBLIC_PATHS = List.of(
            "/actuator/health/**",
            "/actuator/info",
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/error"
    );

    private static final String INTERNAL_PATH = "/internal/**";

    @Bean
    @ConditionalOnMissingBean(JwtDecoder.class)
    public JwtDecoder accessTokenDecoder(final AuthProperties properties) {
        final AuthProperties.Jwt jwt = properties.jwt();

        final NimbusJwtDecoder decoder = NimbusJwtDecoder
                .withPublicKey(RsaKeys.publicKey(jwt.publicKey()))
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();

        decoder.setJwtValidator(
                new DelegatingOAuth2TokenValidator<>(
                        JwtValidators.createDefaultWithIssuer(jwt.issuer()),
                        new JwtClaimValidator<@Nullable List<String>>(
                                "aud",
                                audience -> audience != null && audience.contains(jwt.audience())
                        ),
                        AuthAutoConfiguration::validateNotExpired,
                        new JwtClaimValidator<@Nullable Object>("exp", Objects::nonNull),
                        new JwtClaimValidator<>("sub", AuthAutoConfiguration::hasText),
                        new JwtClaimValidator<>("sid", AuthAutoConfiguration::hasText)
                )
        );

        return decoder;
    }

    @Bean
    @ConditionalOnMissingBean(SecretProvider.class)
    public SecretProvider secretProvider() {
        return new SecureSecretProvider();
    }

    @Bean
    @ConditionalOnMissingBean(MemberSessionValidator.class)
    @ConditionalOnProperty(prefix = "framey.auth.session-check", name = "base-url")
    public MemberSessionValidator httpMemberSessionValidator(final AuthProperties properties) {
        return new HttpMemberSessionValidator(sessionCheckClient(properties));
    }

    @Bean
    @ConditionalOnMissingBean(VisitorSessionValidator.class)
    @ConditionalOnProperty(prefix = "framey.auth.session-check", name = "base-url")
    public VisitorSessionValidator httpVisitorSessionValidator(final AuthProperties properties) {
        return new HttpVisitorSessionValidator(sessionCheckClient(properties));
    }

    @Bean
    @ConditionalOnMissingBean(SecurityFilterChain.class)
    @SuppressWarnings("java:S4502")
    public SecurityFilterChain securityFilterChain(
            final HttpSecurity http,
            final AuthProperties properties,
            final JwtDecoder jwtDecoder,
            final MemberSessionValidator memberSessionValidator,
            final VisitorSessionValidator visitorSessionValidator,
            final VisitorAccessProperties visitorProperties,
            @Qualifier("handlerExceptionResolver") final HandlerExceptionResolver exceptionResolver
    ) {
        final RequestMatcher publicPaths = publicPaths(properties);
        final RequestMatcher internalPaths = matcher(Stream.of(INTERNAL_PATH));

        final AuthFailureHandler failureHandler = new AuthFailureHandler(exceptionResolver);
        final InternalApiAuthenticationFilter internalApiAuthenticationFilter = new InternalApiAuthenticationFilter(
                internalPaths,
                properties.internal().secret(),
                failureHandler
        );

        final BearerAuthenticationFilter bearerAuthenticationFilter = new BearerAuthenticationFilter(
                jwtDecoder,
                memberSessionValidator,
                new OrRequestMatcher(publicPaths, internalPaths),
                matcher(visitorProperties.paths().stream()),
                visitorSessionValidator,
                failureHandler
        );

        return http
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                .authorizeHttpRequests(authorize -> authorize
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(publicPaths).permitAll()
                        .requestMatchers(internalPaths).permitAll()
                        .anyRequest().authenticated()
                )
                .exceptionHandling(handling -> handling.authenticationEntryPoint(failureHandler))
                .addFilterBefore(internalApiAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(bearerAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    @Bean
    public WebMvcConfigurer authUserWebMvcConfigurer() {
        return new WebMvcConfigurer() {

            @Override
            public void addArgumentResolvers(final @NonNull List<HandlerMethodArgumentResolver> resolvers) {
                resolvers.add(new AuthUserArgumentResolver());
            }
        };
    }

    private RestClient sessionCheckClient(final AuthProperties properties) {
        final AuthProperties.SessionCheck sessionCheck = properties.sessionCheck();
        final String internalSecret = properties.internal().secret();
        if (!StringUtils.hasText(internalSecret)) {
            throw new IllegalStateException(AuthErrorCode.INTERNAL_SECRET_NOT_CONFIGURED.getMessage());
        }

        final SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(sessionCheck.connectTimeout());
        requestFactory.setReadTimeout(sessionCheck.readTimeout());

        return RestClient.builder()
                .baseUrl(sessionCheck.baseUrl())
                .defaultHeader(InternalApiAuthenticationFilter.SECRET_HEADER, internalSecret)
                .requestFactory(requestFactory)
                .build();
    }

    private static OAuth2TokenValidatorResult validateNotExpired(final Jwt token) {
        final Instant expiration = token.getExpiresAt();
        if (expiration != null && !Instant.now().isBefore(expiration)) {
            return OAuth2TokenValidatorResult.failure(
                    new OAuth2Error(AuthErrorCode.ACCESS_TOKEN_EXPIRED.getValue())
            );
        }
        return OAuth2TokenValidatorResult.success();
    }

    private RequestMatcher publicPaths(final AuthProperties properties) {
        return matcher(Stream.concat(DEFAULT_PUBLIC_PATHS.stream(), properties.publicPaths().stream()));
    }

    private RequestMatcher matcher(final Stream<String> paths) {
        final List<RequestMatcher> matchers = paths
                .<RequestMatcher>map(PathPatternRequestMatcher.withDefaults()::matcher)
                .toList();

        return matchers.isEmpty() ? request -> false : new OrRequestMatcher(matchers);
    }

    private static boolean hasText(final @Nullable Object value) {
        return value instanceof String text && !text.isBlank();
    }
}
