package com.example.demo.meeting.controller;

import com.example.demo.common.response.ApiResponse;
import com.example.demo.meeting.service.RoomMidpointService;
import com.example.demo.meeting.dto.RoomMidpointResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

/** 모임 코드로 중간지점을 조회하고 각 이동 결과에 참가자 ID·닉네임·출발역을 제공한다. */
@RestController
@RequestMapping(value = "/api/rooms/{code}/midpoints", produces = "application/json")
@Tag(name = "모임")
public class RoomMidpointController {
    private final RoomMidpointService service;

    public RoomMidpointController(RoomMidpointService service) { this.service = service; }

    @GetMapping
    @Operation(operationId = "getRoomMidpoints", summary = "모임 중간지점 추천",
            description = "실제 참가자 3~8명의 저장 출발역으로 계산한다. 기본 후보 5개, 최소 간격 480초. 예상 인원 충족은 불필요하다.")
    public ApiResponse<RoomMidpointResponse> find(@PathVariable String code,
            @RequestParam(defaultValue = "5") int limit,
            @RequestParam(defaultValue = "480") int minGapSeconds) {
        return ApiResponse.ok(service.find(code, limit, minGapSeconds));
    }
}
