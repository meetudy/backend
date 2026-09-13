package com.example.demo.meeting.controller;

import com.example.demo.common.response.ApiResponse;
import com.example.demo.meeting.service.RoomBatchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** 대리 입력 완료 시 모임과 참가자 3~8명을 한 번에 저장하는 API. */
@RestController
@Tag(name = "모임")
public class RoomBatchController {
    private final RoomBatchService service;
    public RoomBatchController(RoomBatchService service) { this.service = service; }

    @PostMapping(value = "/api/rooms/with-participants", produces = "application/json")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createRoomWithParticipants", summary = "모임과 참가자 전원 생성",
            description = "참가자 3~8명에서 예상 인원을 계산한다. 모임·참가자 모두 저장하거나 모두 취소한다. 같은 요청 재전송의 중복 생성 방지는 제공하지 않는다.")
    public ApiResponse<RoomBatchService.Created> create(@RequestBody RoomBatchService.Request request) {
        return ApiResponse.ok(service.create(request));
    }
}
