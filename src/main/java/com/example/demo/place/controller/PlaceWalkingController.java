package com.example.demo.place.controller;

import com.example.demo.common.response.ApiResponse;
import com.example.demo.place.service.PlaceWalkingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

/** 공개 도보 조회 요청을 서비스에 전달한다. 상세 조회와 독립적으로 실패·재시도한다. */
@RestController
@RequestMapping(value = "/api/places/walking-route", produces = "application/json")
@Tag(name = "장소")
public class PlaceWalkingController {
    private final PlaceWalkingService service;

    public PlaceWalkingController(PlaceWalkingService service) { this.service = service; }

    @GetMapping
    @Operation(operationId = "findPlaceWalkingRoute", summary = "역에서 장소까지 도보 경로 조회",
            description = "stationName 필수, placeId 또는 kakaoPlaceId 중 정확히 하나 필수. 로그인·익명 UUID 불필요. "
                    + "역 검색 중심점에서 최단 도보 경로를 조회한다. 시간은 초, 거리는 m, 좌표는 [경도, 위도]. "
                    + "실패 시 추정 시간을 반환하지 않는다. 상세 조회는 별도로 이용할 수 있다.")
    public ApiResponse<PlaceWalkingService.Result> find(
            @RequestParam String stationName,
            @RequestParam(required = false) Long placeId,
            @RequestParam(required = false) String kakaoPlaceId) {
        return ApiResponse.ok(service.find(stationName, placeId, kakaoPlaceId));
    }
}
