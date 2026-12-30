package framey.security.config;

import framey.security.application.port.out.session.MemberSessionValidator;
import framey.security.application.port.out.session.VisitorSessionValidator;
import framey.security.application.port.out.token.SecretProvider;
import framey.security.infrastructure.token.SecureSecretProvider;
import framey.security.presentation.*;

import jakarta.servlet.DispatcherType;

import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.ManagementWebSecurityAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;
import java.util.stream.Stream;

@AutoConfiguration(before = {
        UserDetailsServiceAutoConfiguration.class,
        ServletWebSecurityAutoConfiguration.class,
        ManagementWebSecurityAutoConfiguration.class
})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableWebSecurity
@EnableConfigurationProperties({AuthProperties.class, VisitorAccessProperties.class})
@Import({JwtDecoderConfiguration.class, SessionCheckConfiguration.class})
public class AuthAutoConfiguration {

    private static final List<String> DEFAULT_PUBLIC_PATHS = List.of(
            "/actuator/health/**",
            "/actuator/info",
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/error"
    );

    private static final List<String> INTERNAL_PATHS = List.of("/internal/**", "/api/v1/*/internal/**");

    @Bean
    @ConditionalOnMissingBean(SecretProvider.class)
    public SecretProvider secretProvider() {
        return new SecureSecretProvider();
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
        final RequestMatcher internalPaths = matcher(INTERNAL_PATHS.stream());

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
                        // 내부 경로는 InternalApiAuthenticationFilter가 시크릿으로 인증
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

    private RequestMatcher publicPaths(final AuthProperties properties) {
        return matcher(Stream.concat(DEFAULT_PUBLIC_PATHS.stream(), properties.publicPaths().stream()));
    }

    private RequestMatcher matcher(final Stream<String> paths) {
        final List<RequestMatcher> matchers = paths
                .<RequestMatcher>map(PathPatternRequestMatcher.withDefaults()::matcher)
                .toList();

        return matchers.isEmpty() ? request -> false : new OrRequestMatcher(matchers);
    }
}
