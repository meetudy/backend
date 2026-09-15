package com.example.demo.place.controller;

import com.example.demo.common.response.ApiResponse;
import com.example.demo.place.service.PlaceSubmissionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** 공개 익명 장소 제안 진입점. 승인 권한과 제출자 유형은 클라이언트가 지정하지 않는다. */
@RestController
@RequestMapping(value = "/api/place-submissions", produces = "application/json")
@Tag(name = "장소 제안")
public class PlaceSubmissionController {
    private final PlaceSubmissionService service;
    public PlaceSubmissionController(PlaceSubmissionService service) { this.service = service; }

    @PostMapping(consumes = "application/json")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "submitPlace", summary = "익명 장소 신규·수정 제보",
            description = "카카오 ID와 동일 ID의 place.map.kakao.com 링크, 시설 최소 1개 필수. 모름은 생략/null. "
                    + "등록된 장소도 수정 제보 가능. description은 선택이며 최대 2000자. 접수는 승인이나 추천 노출을 뜻하지 않는다.")
    public ApiResponse<PlaceSubmissionService.Created> submit(@RequestBody PlaceSubmissionService.Request request) {
        return ApiResponse.ok(service.submit(request));
    }

    @PostMapping(consumes = "multipart/form-data")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<PlaceSubmissionService.Created> upload(
            @RequestPart("submission") PlaceSubmissionService.Request request,
            @RequestPart(value = "photos", required = false) java.util.List<org.springframework.web.multipart.MultipartFile> photos) {
        return ApiResponse.ok(service.submit(request, photos));
    }
}
