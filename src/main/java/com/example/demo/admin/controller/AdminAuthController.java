package com.example.demo.admin.controller;

import com.example.demo.admin.repository.AdminRepository;
import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.common.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

/** 세션 로그인 보조 API. 비밀번호 해시나 엔티티 자체는 응답에 포함하지 않는다. */
@RestController
@RequestMapping("/api/admin/auth")
@Tag(name = "관리자 인증")
public class AdminAuthController {
    private final AdminRepository repository;
    public AdminAuthController(AdminRepository repository) { this.repository = repository; }

    @GetMapping("/csrf")
    @Operation(summary = "CSRF 토큰 발급", description = "로그인 전 및 로그인/로그아웃 후 재발급. 쿠키 유지 필요.")
    public ApiResponse<Token> csrf(CsrfToken token) {
        return ApiResponse.ok(new Token(token.getHeaderName(), token.getToken()));
    }

    @GetMapping("/me")
    @Operation(summary = "로그인한 관리자 확인")
    public ApiResponse<Me> me(Authentication authentication) {
        var admin = repository.findByLoginId(authentication.getName()).filter(a -> a.isActive())
                .orElseThrow(() -> new BusinessException(ErrorCode.ADMIN_UNAUTHORIZED));
        return ApiResponse.ok(new Me(admin.getId(), admin.getLoginId(), admin.getDisplayName(), admin.getRole()));
    }
    public record Token(String headerName, String token) {}
    public record Me(Long id, String loginId, String displayName, com.example.demo.admin.entity.AdminRole role) {}
}

