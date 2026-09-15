package com.example.demo.admin.controller;
import com.example.demo.admin.service.*;
import com.example.demo.common.response.ApiResponse;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
/** 세션과 CSRF로 보호된 전체 승인. 선택적인 기본정보 보완을 함께 처리한다. */
@RestController
public class AdminPlaceApprovalController {
    private final AdminPlaceApprovalService service;
    public AdminPlaceApprovalController(AdminPlaceApprovalService service) { this.service=service; }
    @PostMapping("/api/admin/place-submissions/{id}/approve")
    public ApiResponse<AdminPlaceReviewService.Reviewed> approve(Principal principal,@PathVariable Long id,
            @RequestBody(required=false) AdminPlaceApprovalService.BasicInformation basic) {
        return ApiResponse.ok(service.approve(principal==null?null:principal.getName(),id,basic));
    }
}
