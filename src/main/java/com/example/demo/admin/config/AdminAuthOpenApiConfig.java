package com.example.demo.admin.config;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.*;
import io.swagger.v3.oas.models.parameters.*;
import io.swagger.v3.oas.models.responses.*;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.*;
import java.util.List;

/** 필터가 처리하는 로그인·로그아웃도 Swagger에 노출한다. 가짜 컨트롤러는 만들지 않는다. */
@Configuration
public class AdminAuthOpenApiConfig {
    @Bean OpenApiCustomizer adminAuthOperations() {
        return api -> {
            var login = operation("adminLogin", "관리자 세션 로그인")
                    .description("먼저 GET /api/admin/auth/csrf에서 토큰을 받고 쿠키를 유지한다. 로그인 후 CSRF 토큰 재발급.")
                    .requestBody(new RequestBody().required(true).content(new Content().addMediaType(
                            "application/x-www-form-urlencoded", new MediaType().schema(new ObjectSchema()
                                    .addProperty("loginId", new StringSchema())
                                    .addProperty("password", new StringSchema().format("password"))
                                    .required(List.of("loginId", "password"))))));
            api.path("/api/admin/auth/login", new PathItem().post(login));
            api.path("/api/admin/auth/logout", new PathItem().post(operation("adminLogout", "관리자 로그아웃")));
        };
    }
    private Operation operation(String id, String summary) {
        return new Operation().operationId(id).summary(summary).tags(List.of("관리자 인증"))
                .addParametersItem(new HeaderParameter().name("X-CSRF-TOKEN").required(true).schema(new StringSchema()))
                .responses(new ApiResponses().addApiResponse("200", new ApiResponse().description("성공: ApiResponse 봉투"))
                        .addApiResponse("401", new ApiResponse().description("관리자 인증 실패"))
                        .addApiResponse("429", new ApiResponse().description("로그인 5회 실패로 15분 잠금. Retry-After 초"))
                        .addApiResponse("403", new ApiResponse().description("CSRF 또는 권한 오류")));
    }
}

