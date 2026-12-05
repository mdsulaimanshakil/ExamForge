package com.examforge.security;

import com.examforge.auth.AuthCookieService;
import com.examforge.auth.AuthService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.session.NullAuthenticatedSessionStrategy;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.session.SessionManagementFilter;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Dual-chain Spring Security 7 configuration (FROZEN after S03):
 *
 * <ul>
 *   <li>{@code @Order(1)} {@code /api/**}: Stateless OAuth2 JWT resource server accepting {@code
 *       Authorization: Bearer} or {@code ef_access} HttpOnly cookie, rendering RFC 9457 JSON errors.
 *   <li>{@code @Order(2)} {@code /**}: Thymeleaf web UI reading {@code ef_access} (with silent
 *       {@code ef_refresh} rotation), CSRF-protected HTML forms, redirecting unauthenticated
 *       browsers to {@code /login} and forbidden browsers to {@code /403}.
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class SecurityConfig {

    static final String[] PUBLIC_API_ENDPOINTS = {
        "/api/v1/auth/register",
        "/api/v1/auth/login",
        "/api/v1/auth/refresh",
        "/api/v1/auth/logout",
        "/api/v1/time",
        "/api/actuator/health",
        "/api/actuator/health/**",
        "/api/actuator/info",
        "/api/actuator/prometheus",
        "/api/v3/api-docs/**",
        "/api/swagger-ui.html",
        "/api/swagger-ui/**"
    };

    static final String[] PUBLIC_WEB_ENDPOINTS = {
        "/",
        "/login",
        "/register",
        "/logout",
        "/403",
        "/404",
        "/500",
        "/error",
        "/css/**",
        "/js/**",
        "/vendor/**",
        "/favicon.ico"
    };

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    @Order(1)
    SecurityFilterChain apiSecurityFilterChain(
            HttpSecurity http,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver,
            ObjectProvider<JwtDecoder> jwtDecoderProvider,
            ObjectProvider<JwtTokenService> jwtTokenServiceProvider)
            throws Exception {
        var problemHandlers = new ProblemSecurityHandlers(resolver);
        http.securityMatcher("/api/**")
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(h -> h.frameOptions(f -> f.deny())
                        .referrerPolicy(r ->
                                r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN)))
                .authorizeHttpRequests(auth -> auth.requestMatchers(HttpMethod.OPTIONS, "/api/**")
                        .permitAll()
                        .requestMatchers(PUBLIC_API_ENDPOINTS)
                        .permitAll()
                        .anyRequest()
                        .authenticated())
                .exceptionHandling(
                        e -> e.authenticationEntryPoint(problemHandlers).accessDeniedHandler(problemHandlers));

        JwtDecoder jwtDecoder = jwtDecoderProvider.getIfAvailable();
        JwtTokenService jwtTokenService = jwtTokenServiceProvider.getIfAvailable();
        if (jwtDecoder != null && jwtTokenService != null) {
            http.oauth2ResourceServer(oauth2 -> oauth2.bearerTokenResolver(new CookieOrHeaderBearerTokenResolver())
                    .jwt(jwt -> jwt.decoder(jwtDecoder)
                            .jwtAuthenticationConverter(jwtTokenService.jwtAuthenticationConverter()))
                    .authenticationEntryPoint(problemHandlers)
                    .accessDeniedHandler(problemHandlers));
            http.addFilterAfter(new MdcUserIdFilter(), BearerTokenAuthenticationFilter.class);
        }

        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain webSecurityFilterChain(
            HttpSecurity http,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver,
            ObjectProvider<JwtDecoder> jwtDecoderProvider,
            ObjectProvider<JwtTokenService> jwtTokenServiceProvider,
            ObjectProvider<AuthService> authServiceProvider,
            ObjectProvider<AuthCookieService> authCookieServiceProvider)
            throws Exception {
        var problemHandlers = new ProblemSecurityHandlers(resolver);
        http.cors(Customizer.withDefaults())
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(csrf -> csrf.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .sessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy())
                        .ignoringRequestMatchers(SecurityConfig::isJsonRequest))
                .headers(h -> h.frameOptions(f -> f.deny())
                        .referrerPolicy(r ->
                                r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN)))
                .authorizeHttpRequests(auth -> auth.requestMatchers(HttpMethod.OPTIONS, "/**")
                        .permitAll()
                        .requestMatchers(PUBLIC_WEB_ENDPOINTS)
                        .permitAll()
                        .anyRequest()
                        .authenticated())
                .exceptionHandling(e -> e.authenticationEntryPoint((request, response, ex) -> {
                            if (isBrowserHtmlRequest(request)) {
                                response.sendRedirect("/login");
                            } else {
                                problemHandlers.commence(request, response, ex);
                            }
                        })
                        .accessDeniedHandler((request, response, ex) -> {
                            if (isBrowserHtmlRequest(request)) {
                                response.sendRedirect("/403");
                            } else {
                                problemHandlers.handle(request, response, ex);
                            }
                        }));

        JwtDecoder jwtDecoder = jwtDecoderProvider.getIfAvailable();
        JwtTokenService jwtTokenService = jwtTokenServiceProvider.getIfAvailable();
        AuthService authService = authServiceProvider.getIfAvailable();
        AuthCookieService authCookieService = authCookieServiceProvider.getIfAvailable();
        if (jwtDecoder != null && jwtTokenService != null && authService != null && authCookieService != null) {
            var refreshFilter =
                    new WebJwtSilentRefreshFilter(jwtDecoder, jwtTokenService, authService, authCookieService);
            http.addFilterBefore(refreshFilter, UsernamePasswordAuthenticationFilter.class);
            http.addFilterAfter(new MdcUserIdFilter(), WebJwtSilentRefreshFilter.class);
        }
        http.addFilterAfter(new CsrfCookieFilter(), SessionManagementFilter.class);

        return http.build();
    }

    /**
     * Eagerly materializes deferred {@link CsrfToken} cookies before Thymeleaf starts streaming HTML
     * so {@code Set-Cookie: XSRF-TOKEN=...} is never dropped after response headers commit.
     */
    private static final class CsrfCookieFilter extends OncePerRequestFilter {
        @Override
        protected void doFilterInternal(
                HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
                throws ServletException, IOException {
            CsrfToken csrfToken = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
            if (csrfToken != null) {
                csrfToken.getToken();
            }
            filterChain.doFilter(request, response);
        }
    }

    private static boolean isBrowserHtmlRequest(HttpServletRequest request) {
        String accept = request.getHeader(HttpHeaders.ACCEPT);
        String hxRequest = request.getHeader("HX-Request");
        return (accept != null && accept.contains(MediaType.TEXT_HTML_VALUE)) || "true".equalsIgnoreCase(hxRequest);
    }

    private static boolean isJsonRequest(HttpServletRequest request) {
        String contentType = request.getContentType();
        return contentType != null && contentType.startsWith(MediaType.APPLICATION_JSON_VALUE);
    }
}
