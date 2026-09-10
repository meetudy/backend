package com.example.demo.common.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;

/** 브라우저 프론트엔드가 백엔드 API를 호출할 때 적용할 CORS 정책을 등록한다. */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    private static final String[] ALLOWED_METHODS = {
            "GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"
    };

    private final String[] allowedOriginPatterns;
    private final String[] adminOrigins;

    public CorsConfig(
            @Value("${app.cors.allowed-origin-patterns:}") String[] allowedOriginPatterns,
            @Value("${ADMIN_CORS_ALLOWED_ORIGINS:}") String[] adminOrigins) {
        this.adminOrigins = Arrays.stream(adminOrigins).map(String::trim).filter(s -> !s.isEmpty()).toArray(String[]::new);
        this.allowedOriginPatterns = Arrays.stream(allowedOriginPatterns)
                .map(String::trim)
                .filter(pattern -> !pattern.isEmpty())
                .toArray(String[]::new);
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        // 관리자 쿠키는 명시한 출처에서만 허용한다. 일반 API의 넓은 개발 패턴을 공유하지 않는다.
        registry.addMapping("/api/admin/**").allowedOrigins(adminOrigins)
                .allowedMethods(ALLOWED_METHODS).allowedHeaders("*").allowCredentials(true).maxAge(3600);
        // 허용 출처가 없으면 매핑 자체를 만들지 않아 기본값인 cross-origin 거부 상태를 유지한다.
        // 운영 환경에서 환경변수를 빠뜨렸을 때 모든 출처가 열리는 것보다 안전하게 실패하도록 한 선택이다.
        if (allowedOriginPatterns.length == 0) {
            return;
        }

        registry.addMapping("/**")
                // Expo Web 개발 주소는 PC의 LAN IP와 포트가 바뀔 수 있어 local 프로필에서 패턴으로 받는다.
                // Expo Go의 네이티브 fetch는 브라우저가 아니므로 이 정책의 적용 대상이 아니다.
                .allowedOriginPatterns(allowedOriginPatterns)
                .allowedMethods(ALLOWED_METHODS)
                .allowedHeaders("*")
                // 현재 인증은 쿠키가 아니라 hostToken 값으로 하므로 credential 쿠키를 허용하지 않는다.
                .allowCredentials(false)
                // 브라우저가 같은 사전 요청 결과를 1시간 재사용해 불필요한 OPTIONS 요청을 줄인다.
                .maxAge(3600);
    }
}
