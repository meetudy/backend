package com.example.demo.admin.config;

import com.example.demo.admin.repository.AdminRepository;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.common.response.ApiResponse;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;

/** 관리자만 세션 인증한다. 일반 API는 인증 쿠키를 사용하지 않는 기존 계약을 유지한다. */
@Configuration
@EnableWebSecurity
public class AdminSecurityConfig {
    @Bean PasswordEncoder adminPasswordEncoder() { return new BCryptPasswordEncoder(); }

    @Bean UserDetailsService adminUsers(AdminRepository repository) {
        return loginId -> {
            var admin = repository.findByLoginId(loginId)
                    .orElseThrow(() -> new UsernameNotFoundException("Invalid credentials"));
            return User.withUsername(admin.getLoginId()).password(admin.passwordHashForAuthentication())
                    .roles("ADMIN").disabled(!admin.isActive()).build();
        };
    }

    @Bean
    AdminLoginAttempts adminLoginAttempts(UserDetailsService adminUsers, PasswordEncoder encoder) {
        var provider = new org.springframework.security.authentication.dao.DaoAuthenticationProvider(adminUsers);
        provider.setPasswordEncoder(encoder);
        return new AdminLoginAttempts(provider, java.time.Clock.systemUTC());
    }

    @Bean @Order(1)
    SecurityFilterChain adminChain(HttpSecurity http, ObjectMapper mapper, AdminRepository repository) throws Exception {
        http.securityMatcher("/api/admin/**")
                .cors(cors -> {})
                .requestCache(cache -> cache.disable()) // API를 로그인 HTML로 리다이렉트하지 않는다.
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                // CSRF 기본 활성: 로그인·로그아웃에도 토큰이 필요하다.
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(org.springframework.http.HttpMethod.GET, "/api/admin/auth/csrf").permitAll()
                        .requestMatchers(org.springframework.http.HttpMethod.POST, "/api/admin/auth/login").permitAll()
                        // 로그인 이후 비활성화된 계정도 다음 보호 요청에서 즉시 차단한다.
                        .anyRequest().access((authentication, context) -> {
                            var principal = authentication.get();
                            boolean allowed = principal != null && principal.getAuthorities().stream()
                                    .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"))
                                    && repository.findByLoginId(principal.getName()).map(a -> a.isActive() && AdminAccessPolicy.allows(a.getRole(),
                                            context.getRequest().getMethod(), context.getRequest().getRequestURI().substring(context.getRequest().getContextPath().length()))).orElse(false);
                            return new org.springframework.security.authorization.AuthorizationDecision(allowed);
                        }))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((req, res, error) -> failure(res, mapper, ErrorCode.ADMIN_UNAUTHORIZED))
                        .accessDeniedHandler((req, res, error) -> failure(res, mapper, ErrorCode.ADMIN_FORBIDDEN)))
                .formLogin(login -> login.loginProcessingUrl("/api/admin/auth/login")
                        .usernameParameter("loginId").passwordParameter("password")
                        .successHandler((req, res, auth) -> write(res, mapper, 200, ApiResponse.ok(java.util.Map.of("authenticated", true))))
                        .failureHandler((req, res, error) -> {
                            if (error instanceof AdminLoginAttempts.Limited limited) {
                                res.setHeader("Retry-After", Long.toString(limited.retryAfter()));
                                failure(res, mapper, ErrorCode.ADMIN_LOGIN_LOCKED);
                            } else failure(res, mapper, ErrorCode.ADMIN_UNAUTHORIZED);
                        }))
                .logout(logout -> logout.logoutUrl("/api/admin/auth/logout")
                        .invalidateHttpSession(true).clearAuthentication(true).deleteCookies("JSESSIONID")
                        .logoutSuccessHandler((req, res, auth) -> write(res, mapper, 200, ApiResponse.ok(java.util.Map.of("authenticated", false)))));
        return http.build();
    }

    @Bean @Order(2)
    SecurityFilterChain publicChain(HttpSecurity http) throws Exception {
        return http.cors(cors -> {}).csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable())
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll()
                        .requestMatchers(org.springframework.http.HttpMethod.GET, "/", "/ping", "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**",
                                "/api/place-photos/{id}", "/api/places/{placeId}/content", "/api/subway/stations", "/api/subway/distance", "/api/midpoints", "/api/rooms/{code}", "/api/rooms/{code}/midpoints",
                                "/api/stations/{stationName}/places", "/api/place-submissions/search", "/api/places/rating/me", "/api/places/detail", "/api/places/walking-route").permitAll()
                        .requestMatchers(org.springframework.http.HttpMethod.PUT, "/api/places/rating").permitAll()
                        .requestMatchers(org.springframework.http.HttpMethod.POST, "/api/rooms", "/api/rooms/with-participants", "/api/place-submissions", "/api/rooms/{code}/participants").permitAll()
                        .requestMatchers(org.springframework.http.HttpMethod.DELETE, "/api/rooms/{code}/participants/{id}").permitAll()
                        .anyRequest().denyAll()).build();
    }

    private static void failure(HttpServletResponse response, ObjectMapper mapper, ErrorCode code) throws IOException {
        write(response, mapper, code.getStatus().value(), ApiResponse.fail(code, code.getDefaultMessage()));
    }
    private static void write(HttpServletResponse response, ObjectMapper mapper, int status, Object body) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write(mapper.writeValueAsString(body));
    }
}



