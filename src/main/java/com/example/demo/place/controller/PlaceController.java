package com.example.demo.place.controller;

import com.example.demo.common.response.ApiResponse;
import com.example.demo.place.dto.PlaceResponse;
import com.example.demo.place.service.PlaceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

/** 기존 API와 같은 응답 봉투로 역 주변 장소 추천을 노출한다. 조회이므로 GET을 사용한다. */
@RestController
@RequestMapping("/api/stations")
@Tag(name = "장소", description = "800m 이내 자체 장소와 Kakao 실시간 카페 추천")
public class PlaceController {
    private final PlaceService service;

    public PlaceController(PlaceService service) {
        this.service = service;
    }

    // Operation/Parameter는 실행 로직을 바꾸지 않고 Swagger에서 프론트가 읽을 계약을 설명한다.
    @GetMapping(value = "/{stationName}/places", produces = "application/json")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "추천 조회 성공", useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "STATION_NOT_FOUND: 없는 대표 역 이름",
            content = @io.swagger.v3.oas.annotations.media.Content(schema = @io.swagger.v3.oas.annotations.media.Schema(implementation = ApiResponse.class)))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "502", description = "PLACE_PROVIDER_UNAVAILABLE: 외부 장소 조회 실패",
            content = @io.swagger.v3.oas.annotations.media.Content(schema = @io.swagger.v3.oas.annotations.media.Schema(implementation = ApiResponse.class)))
    @Operation(operationId = "findStationPlaces", summary = "역 주변 장소 추천", description = """
            역 평균 중심점 직선거리 800m 이내. 도보 거리·빈자리·대화 가능 여부를 보장하지 않는다.
            좌석/공간 → 콘센트/Wi-Fi → 예약 → 거리 순으로 정렬한다. 미확인 시설은 UNKNOWN이다.
            테이크아웃/무인 후보는 후순위. 자체 장소와 Kakao ID가 같으면 자체 정보를 유지한다.
            Kakao 최대 3페이지를 실시간 조회하며 결과는 저장하지 않는다. 전체 병합 목록을 반환한다.
            없는 역은 404, 외부 HTTP/연결 실패 또는 잘못된 외부 좌표는 502.
            """)
    public ApiResponse<PlaceResponse> find(
            @Parameter(description = "역 검색 API가 반환한 대표 역 이름", example = "왕십리")
            @PathVariable String stationName) {
        return ApiResponse.ok(service.find(stationName));
    }
}
