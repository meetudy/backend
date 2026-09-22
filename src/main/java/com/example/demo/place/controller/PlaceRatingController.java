package com.example.demo.place.controller;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.common.response.ApiResponse;
import com.example.demo.place.service.PlaceRatingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

/** 익명 별점 HTTP 요청을 검증해 서비스에 전달한다. 숫자의 자동 절삭·문자열 변환은 허용하지 않는다. */
@RestController
@RequestMapping(value = "/api/places/rating", produces = "application/json")
@Tag(name = "익명 별점")
public class PlaceRatingController {
    private final PlaceRatingService service;

    public PlaceRatingController(PlaceRatingService service) { this.service = service; }

    @PutMapping(consumes = "application/json")
    @Operation(operationId = "savePlaceRating", summary = "별점 저장·수정",
            description = "장소마다 같은 익명 UUID의 현재 점수 하나를 유지한다. placeId 또는 kakaoPlaceId 중 하나 필수. "
                    + "외부 전용 장소 저장에는 stationName도 필요하다. 최초 저장·수정 모두 200. "
                    + "점수는 JSON 정수 1~5이며 소수·문자열은 400. 비공개/없는 장소 또는 재검색 미발견은 404, 외부 조회 실패는 502.")
    public ApiResponse<PlaceRatingService.Saved> save(
            @RequestHeader("X-Anonymous-Id") String anonymousId,
            @RequestBody SaveRequest request) {
        return ApiResponse.ok(service.save(anonymousId,
                new PlaceRatingService.Selection(request.validatedPlaceId(), request.kakaoPlaceId(), request.stationName()),
                request.validatedScore()));
    }

    @GetMapping("/me")
    @Operation(operationId = "findMyPlaceRating", summary = "내 별점 조회",
            description = "placeId 또는 kakaoPlaceId 중 하나 필수. 외부 검색·공통 ID 생성 없이 조회한다. "
                    + "평가가 없으면 myRating=null. 존재하지 않는 명시적 placeId 또는 비공개 장소는 404.")
    public ApiResponse<PlaceRatingService.MyRating> mine(
            @RequestHeader("X-Anonymous-Id") String anonymousId,
            @RequestParam(required = false) Long placeId,
            @RequestParam(required = false) String kakaoPlaceId) {
        return ApiResponse.ok(service.findMine(anonymousId,
                new PlaceRatingService.Selection(placeId, kakaoPlaceId, null)));
    }

    /** 숫자 필드만 원래 JSON 타입을 보존해 4.5→4 같은 자동 변환을 차단한다. */
    public record SaveRequest(
            @Schema(type = "integer", format = "int64", implementation = Long.class, minimum = "1") JsonNode placeId,
            @Schema(description = "카카오 장소 ID. placeId와 둘 중 하나만 전달", example = "123456789") String kakaoPlaceId,
            @Schema(description = "외부 전용 장소 저장 시 필요한 대표 역 이름", example = "강남") String stationName,
            @Schema(type = "integer", implementation = Integer.class, minimum = "1", maximum = "5",
                    requiredMode = Schema.RequiredMode.REQUIRED) JsonNode score) {
        Long validatedPlaceId() {
            if (placeId == null || placeId.isNull()) return null;
            if (!placeId.isIntegralNumber() || !placeId.canConvertToLong() || placeId.longValue() <= 0) throw invalid();
            return placeId.longValue();
        }

        int validatedScore() {
            if (score == null || !score.isIntegralNumber() || !score.canConvertToInt()
                    || score.intValue() < 1 || score.intValue() > 5) throw invalid();
            return score.intValue();
        }

        private static BusinessException invalid() { return new BusinessException(ErrorCode.INVALID_PARAMETER); }
    }
}
