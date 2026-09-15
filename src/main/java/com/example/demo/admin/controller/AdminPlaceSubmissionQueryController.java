package com.example.demo.admin.controller;

import com.example.demo.admin.service.AdminPlaceSubmissionQueryService;
import com.example.demo.common.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;

/** 관리자 세션으로만 대기·처리된 제보 목록과 상세를 읽는다. */
@RestController
@RequestMapping(value = "/api/admin/place-submissions", produces = "application/json")
public class AdminPlaceSubmissionQueryController {
    private final AdminPlaceSubmissionQueryService service;
    public AdminPlaceSubmissionQueryController(AdminPlaceSubmissionQueryService service) { this.service = service; }

    @GetMapping
    @Operation(summary = "관리자 제보 목록", description = "기본 PENDING, 전체 ALL. page는 0부터, size는 1~100이며 기본 20. 최신순.")
    public ApiResponse<AdminPlaceSubmissionQueryService.ListResult> list(Principal principal,
            @RequestParam(defaultValue = "PENDING") String status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.list(principal == null ? null : principal.getName(), status, page, size));
    }

    @GetMapping("/{id}")
    @Operation(summary = "관리자 제보 상세", description = "제보 시설·근거·공공데이터 비교·지도 좌표·반려 사유. 사진·설명 확장은 후속.")
    public ApiResponse<AdminPlaceSubmissionQueryService.Detail> detail(Principal principal, @PathVariable Long id) {
        return ApiResponse.ok(service.detail(principal == null ? null : principal.getName(), id));
    }
}
