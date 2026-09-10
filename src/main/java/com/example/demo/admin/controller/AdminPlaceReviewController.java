package com.example.demo.admin.controller;

import com.example.demo.admin.service.AdminPlaceReviewService;
import com.example.demo.common.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;

/** 관리자 심사 API. 심사자 ID는 요청 본문 대신 인증된 세션에서 가져온다. */
@RestController
@RequestMapping(value = "/api/admin/place-submissions", produces = "application/json")
public class AdminPlaceReviewController {
    private final AdminPlaceReviewService service;

    public AdminPlaceReviewController(AdminPlaceReviewService service) { this.service = service; }

    @PostMapping("/{id}/reject")
    @Operation(operationId = "rejectPlaceSubmission", summary = "장소 제안 반려",
            description = "모든 관리자 등급 허용. 세션과 CSRF 토큰 필요. 사유 1~500자, 이미 처리됐으면 409.")
    public ApiResponse<AdminPlaceReviewService.Reviewed> reject(
            Principal principal, @PathVariable Long id,
            @RequestBody AdminPlaceReviewService.RejectRequest request) {
        return ApiResponse.ok(service.reject(principal == null ? null : principal.getName(), id, request));
    }
}
