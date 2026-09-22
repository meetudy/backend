package com.example.demo.place.controller;

import com.example.demo.common.response.ApiResponse;
import com.example.demo.place.dto.PlaceDetailResponse;
import com.example.demo.place.service.PlaceDetailService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

/** 공개 상세 조회 요청을 서비스에 전달한다. 내 별점과 도보 경로는 별도 조회한다. */
@RestController
@RequestMapping(value = "/api/places/detail", produces = "application/json")
@Tag(name = "장소")
public class PlaceDetailController {
    private final PlaceDetailService service;

    public PlaceDetailController(PlaceDetailService service) { this.service = service; }

    @GetMapping
    @Operation(operationId = "findPlaceDetail", summary = "장소 상세 조회",
            description = "placeId 또는 kakaoPlaceId 중 하나 필수. 외부 전용 장소는 stationName도 필요하다. "
                    + "승인 정보·사진·시설·평균 별점을 반환한다. 미등록 외부 장소의 placeId는 null이며 조회로 ID를 생성하지 않는다. "
                    + "없는/비공개 장소 또는 재검색 미발견은 404, 외부 조회 실패는 502. 로그인과 익명 UUID는 필요 없다.")
    public ApiResponse<PlaceDetailResponse> find(
            @RequestParam(required = false) Long placeId,
            @RequestParam(required = false) String kakaoPlaceId,
            @RequestParam(required = false) String stationName) {
        return ApiResponse.ok(service.find(placeId, kakaoPlaceId, stationName));
    }
}
