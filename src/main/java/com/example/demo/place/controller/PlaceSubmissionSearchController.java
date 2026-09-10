package com.example.demo.place.controller;

import com.example.demo.common.response.ApiResponse;
import com.example.demo.place.service.PlaceSubmissionSearchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

/** 제안 화면의 검색 진입점. 검색과 접수는 별도 요청이며 검색은 DB를 변경하지 않는다. */
@RestController
@RequestMapping(value = "/api/place-submissions/search", produces = "application/json")
@Tag(name = "장소 제안")
public class PlaceSubmissionSearchController {
    private final PlaceSubmissionSearchService service;
    public PlaceSubmissionSearchController(PlaceSubmissionSearchService service) { this.service = service; }

    @GetMapping
    @Operation(operationId = "searchSubmissionPlaces", summary = "제안할 카페 검색",
            description = "검색어 1~100자, 페이지 1~3(기본 1), 페이지당 최대 15개. 이름·주소는 실시간 표시 전용. "
                    + "등록된 ID는 registered=true와 curatedPlaceId 반환. 마지막 페이지 hasNext=false. 오류 400/502.")
    public ApiResponse<PlaceSubmissionSearchService.Result> search(@RequestParam String query,
            @RequestParam(defaultValue = "1") int page) {
        return ApiResponse.ok(service.search(query, page));
    }
}
