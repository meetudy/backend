package com.example.demo.meeting.controller;

import com.example.demo.common.response.ApiResponse;
import com.example.demo.meeting.service.RoomService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** 모임 생성·조회 API. 상태 변경 정책이 미합의인 참가자 수정·확정은 아직 노출하지 않는다. */
@RestController
@RequestMapping(value = "/api/rooms", produces = "application/json")
@Tag(name = "모임", description = "모임 생성과 참가자·확정 정보 조회")
public class RoomController {
    private final RoomService service;
    public RoomController(RoomService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED) // ResponseEntity 없이 생성 성공을 HTTP 201로 알린다.
    @Operation(operationId = "createRoom", summary = "모임 생성",
            description = "제목 1~100자, 예상 인원 3명 이상. 모임 일시는 오프셋 포함 선택값. hostToken은 이 응답에만 포함한다.")
    public ApiResponse<RoomService.Created> create(@RequestBody RoomService.CreateRequest request) {
        return ApiResponse.ok(service.create(request));
    }

    @GetMapping("/{code}")
    @Operation(operationId = "getRoom", summary = "모임 조회",
            description = "초대 코드로 조회. hostToken은 반환하지 않는다. 없는 모임은 404. 만료 차단 설정 ON이면 만료 모임은 410. 기본 OFF.")
    public ApiResponse<RoomService.Detail> find(@PathVariable String code) {
        return ApiResponse.ok(service.find(code));
    }
}
