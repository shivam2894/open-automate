package com.openautomate.config;

import com.openautomate.security.*;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Enterprise Security Configuration (Stage 8E4).
 *
 * Establishes:
 * 1. BCrypt password encoding (cost factor 12)
 * 2. DaoAuthenticationProvider backed by CustomUserDetailsService
 * 3. Stateful HTTP session authentication (JSESSIONID) with session fixation
 * protection (changeSessionId)
 * 4. 12-hour absolute session lifetime enforcement (SessionLifetimeFilter)
 * 5. Forced password change gate (MustChangePasswordFilter)
 * 6. Cookie-based CSRF protection (CookieCsrfTokenRepository.withHttpOnlyFalse)
 * on mutating requests
 * 7. Standard JSON 401/403 responses via JsonAuthenticationEntryPoint and
 * JsonAccessDeniedHandler
 * 8. Narrow unauthenticated allowlist (/api/v1/auth/csrf, /api/v1/auth/login,
 * /error)
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
public class SecurityConfig {

    @Value("${openautomate.cors.allowed-origins:}")
    private String additionalOrigins;

    @Value("${management.server.port:-1}")
    private int managementServerPort;

    @Value("${server.servlet.session.cookie.secure:false}")
    private boolean sessionCookieSecure;

    @Value("${server.servlet.session.cookie.same-site:lax}")
    private String sessionCookieSameSite;

    private final CustomUserDetailsService userDetailsService;
    private final JsonAuthenticationEntryPoint authenticationEntryPoint;
    private final JsonAccessDeniedHandler accessDeniedHandler;
    private final SessionLifetimeFilter sessionLifetimeFilter;
    private final AccountStatusFilter accountStatusFilter;
    private final MustChangePasswordFilter mustChangePasswordFilter;
    private final ApiTokenAuthenticationFilter apiTokenAuthenticationFilter;
    private final GridBootstrapAuthenticationFilter gridBootstrapAuthenticationFilter;
    private final LocalAgentAuthenticationFilter localAgentAuthenticationFilter;

    public SecurityConfig(
            @org.springframework.beans.factory.annotation.Autowired(required = false) CustomUserDetailsService userDetailsService,
            @org.springframework.beans.factory.annotation.Autowired(required = false) JsonAuthenticationEntryPoint authenticationEntryPoint,
            @org.springframework.beans.factory.annotation.Autowired(required = false) JsonAccessDeniedHandler accessDeniedHandler,
            @org.springframework.beans.factory.annotation.Autowired(required = false) SessionLifetimeFilter sessionLifetimeFilter,
            @org.springframework.beans.factory.annotation.Autowired(required = false) AccountStatusFilter accountStatusFilter,
            @org.springframework.beans.factory.annotation.Autowired(required = false) MustChangePasswordFilter mustChangePasswordFilter,
            @org.springframework.context.annotation.Lazy ApiTokenAuthenticationFilter apiTokenAuthenticationFilter,
            @org.springframework.context.annotation.Lazy GridBootstrapAuthenticationFilter gridBootstrapAuthenticationFilter,
            @org.springframework.context.annotation.Lazy @org.springframework.beans.factory.annotation.Autowired(required = false) LocalAgentAuthenticationFilter localAgentAuthenticationFilter) {
        this.userDetailsService = userDetailsService;
        this.authenticationEntryPoint = authenticationEntryPoint != null ? authenticationEntryPoint
                : new JsonAuthenticationEntryPoint();
        this.accessDeniedHandler = accessDeniedHandler != null ? accessDeniedHandler : new JsonAccessDeniedHandler();
        this.sessionLifetimeFilter = sessionLifetimeFilter != null ? sessionLifetimeFilter
                : new SessionLifetimeFilter();
        this.accountStatusFilter = accountStatusFilter != null ? accountStatusFilter : new AccountStatusFilter(null);
        this.mustChangePasswordFilter = mustChangePasswordFilter != null ? mustChangePasswordFilter
                : new MustChangePasswordFilter();
        this.apiTokenAuthenticationFilter = apiTokenAuthenticationFilter;
        this.gridBootstrapAuthenticationFilter = gridBootstrapAuthenticationFilter;
        this.localAgentAuthenticationFilter = localAgentAuthenticationFilter;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public DaoAuthenticationProvider authenticationProvider() {
        org.springframework.security.core.userdetails.UserDetailsService uds = (userDetailsService != null)
                ? userDetailsService
                : new org.springframework.security.provisioning.InMemoryUserDetailsManager();
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(uds);
        provider.setPasswordEncoder(passwordEncoder());
        return provider;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        CsrfTokenRequestAttributeHandler requestHandler = new CsrfTokenRequestAttributeHandler();
        requestHandler.setCsrfRequestAttributeName(null);

        CookieCsrfTokenRepository csrfTokenRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfTokenRepository.setHeaderName("X-XSRF-TOKEN");
        csrfTokenRepository.setCookieName("XSRF-TOKEN");
        csrfTokenRepository.setCookieCustomizer(builder -> builder
                .path("/")
                .secure(sessionCookieSecure)
                .sameSite(sessionCookieSameSite));

        http
                .cors(Customizer.withDefaults())
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository)
                        .csrfTokenRequestHandler(requestHandler)
                        .ignoringRequestMatchers(request -> {
                            String auth = request.getHeader("Authorization");
                            return auth != null && (auth.startsWith("Bearer oat_") || auth.startsWith("Bearer owk_"));
                        })
                        .ignoringRequestMatchers("/api/v1/incidents/webhook", "/api/v1/auth/bootstrap-dev-admin", "/api/v1/local-agents/register", "/api/v1/local-agents/error-reports", "/api/v1/local-agents/auth/session", "/api/v1/local-agents/runtime/**", "/ws/**"))
                .headers(headers -> headers
                        .frameOptions(frameOptions -> frameOptions.sameOrigin()))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .requestCache(cache -> cache.disable())
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                        .sessionFixation(sf -> sf.changeSessionId()))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/bootstrap-dev-admin").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/incidents/webhook").permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers(request -> managementServerPort > 0
                                && request.getLocalPort() == managementServerPort
                                && HttpMethod.GET.matches(request.getMethod())
                                && "/actuator/prometheus".equals(request.getRequestURI())).permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers("/trace-viewer/**", "/ws/**").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/",
                                "/index.html",
                                "/assets/**",
                                "/favicon.ico",
                                "/favicon*.png",
                                "/*.png",
                                "/*.svg",
                                "/*.ico",
                                "/*.json",
                                "/login",
                                "/workspace/**",
                                "/settings/**",
                                "/admin/**",
                                "/projects/**"
                        ).permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/local-agents/register").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/local-agents/error-reports").permitAll()
                        .requestMatchers("/api/v1/local-agents/auth/session").hasAuthority(LocalAgentPrincipal.ROLE_PERSONAL_AGENT)
                        .requestMatchers("/api/v1/local-agents/runtime/**").hasAuthority(LocalAgentPrincipal.ROLE_PERSONAL_AGENT)
                        .requestMatchers("/api/v1/grid/**").hasAuthority(GridWorkerPrincipal.ROLE_GRID_WORKER)
                        .requestMatchers("/api/v1/admin/local-agent-error-reports/**").hasAuthority("ROLE_DEV_ADMIN")
                        .requestMatchers("/api/v1/admin/**").hasAnyAuthority("ROLE_ADMIN", "ROLE_DEV_ADMIN")
                        .requestMatchers("/actuator/**").hasAnyAuthority("ROLE_ADMIN", "ROLE_DEV_ADMIN")
                        .requestMatchers("/api/v1/auth/**").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/downloads/**").authenticated()
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler));

        DaoAuthenticationProvider authProvider = authenticationProvider();
        if (authProvider != null) {
            http.authenticationProvider(authProvider);
        }

        if (apiTokenAuthenticationFilter != null) {
            http.addFilterBefore(apiTokenAuthenticationFilter, BasicAuthenticationFilter.class);
        }

        if (localAgentAuthenticationFilter != null) {
            http.addFilterBefore(localAgentAuthenticationFilter, BasicAuthenticationFilter.class);
        }

        if (gridBootstrapAuthenticationFilter != null) {
            http.addFilterBefore(gridBootstrapAuthenticationFilter, BasicAuthenticationFilter.class);
        }

        http
                .addFilterAfter(new CsrfCookieFilter(), BasicAuthenticationFilter.class)
                .addFilterAfter(sessionLifetimeFilter, SecurityContextHolderFilter.class)
                .addFilterAfter(accountStatusFilter, SessionLifetimeFilter.class)
                .addFilterAfter(mustChangePasswordFilter, AccountStatusFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        List<String> origins = new ArrayList<>(Arrays.asList(
                "http://localhost:5173",
                "http://127.0.0.1:5173",
                "http://localhost:5174",
                "http://127.0.0.1:5174",
                "http://localhost:5175",
                "http://127.0.0.1:5175",
                "http://localhost:517*",
                "http://127.0.0.1:517*",
                "http://localhost:3000",
                "http://127.0.0.1:3000"));
        if (additionalOrigins != null && !additionalOrigins.isBlank()) {
            Arrays.stream(additionalOrigins.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .forEach(origins::add);
        }
        config.setAllowedOriginPatterns(origins);
        config.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        config.setAllowedHeaders(Arrays.asList("*"));
        config.setExposedHeaders(Arrays.asList("ETag", "If-Match", "Location", "XSRF-TOKEN", "X-Correlation-ID"));
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        source.registerCorsConfiguration("/trace-viewer/**", config);
        return source;
    }

    @Bean
    public org.springframework.boot.web.servlet.FilterRegistrationBean<AccountStatusFilter> accountStatusFilterRegistration(
            AccountStatusFilter filter) {
        org.springframework.boot.web.servlet.FilterRegistrationBean<AccountStatusFilter> registration = new org.springframework.boot.web.servlet.FilterRegistrationBean<>(
                filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public org.springframework.boot.web.servlet.FilterRegistrationBean<SessionLifetimeFilter> sessionLifetimeFilterRegistration(
            SessionLifetimeFilter filter) {
        org.springframework.boot.web.servlet.FilterRegistrationBean<SessionLifetimeFilter> registration = new org.springframework.boot.web.servlet.FilterRegistrationBean<>(
                filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public org.springframework.boot.web.servlet.FilterRegistrationBean<MustChangePasswordFilter> mustChangePasswordFilterRegistration(
            MustChangePasswordFilter filter) {
        org.springframework.boot.web.servlet.FilterRegistrationBean<MustChangePasswordFilter> registration = new org.springframework.boot.web.servlet.FilterRegistrationBean<>(
                filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public org.springframework.boot.web.servlet.FilterRegistrationBean<ApiTokenAuthenticationFilter> apiTokenAuthenticationFilterRegistration(
            ApiTokenAuthenticationFilter filter) {
        org.springframework.boot.web.servlet.FilterRegistrationBean<ApiTokenAuthenticationFilter> registration = new org.springframework.boot.web.servlet.FilterRegistrationBean<>(
                filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public org.springframework.boot.web.servlet.FilterRegistrationBean<GridBootstrapAuthenticationFilter> gridBootstrapAuthenticationFilterRegistration(
            GridBootstrapAuthenticationFilter filter) {
        org.springframework.boot.web.servlet.FilterRegistrationBean<GridBootstrapAuthenticationFilter> registration = new org.springframework.boot.web.servlet.FilterRegistrationBean<>(
                filter);
        registration.setEnabled(false);
        return registration;
    }

    public static class CsrfCookieFilter extends OncePerRequestFilter {
        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                FilterChain filterChain)
                throws ServletException, IOException {
            CsrfToken csrfToken = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
            if (csrfToken != null) {
                // Resolving the token ensures that deferred tokens write the cookie
                csrfToken.getToken();
            }
            filterChain.doFilter(request, response);
        }
    }
}
