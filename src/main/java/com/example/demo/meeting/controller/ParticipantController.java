package com.example.demo.meeting.controller;

import com.example.demo.common.response.ApiResponse;
import com.example.demo.meeting.service.ParticipantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** 참가자 단건 입력 API. 접속자를 식별하지 않고 모임 코드로 참여한다. */
@RestController
@RequestMapping(value = "/api/rooms/{code}/participants", produces = "application/json")
@Tag(name = "모임")
public class ParticipantController {
    private final ParticipantService service;
    public ParticipantController(ParticipantService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED) // 공통 응답 봉투를 유지하면서 생성 성공을 201로 알린다.
    @Operation(operationId = "addParticipant", summary = "참가자 한 명 추가",
            description = "OPEN 모임에 닉네임 1~30자와 지원 대표 역 이름을 저장한다. 닉네임 양끝 공백 제거, 방 안 중복 금지, 실제 최대 8명. 로그인·방장 토큰 불필요.")
    public ApiResponse<ParticipantService.Added> add(@PathVariable String code,
            @RequestBody ParticipantService.Request request) {
        return ApiResponse.ok(service.add(code, request));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT) // 명세의 204는 본문이 없으므로 성공 봉투도 반환하지 않는다.
    @Operation(operationId = "deleteParticipant", summary = "참가자 한 명 삭제",
            description = "OPEN 모임의 참가자를 삭제한다. 로그인·방장 토큰 불필요. 다른 모임 소속 또는 없는 참가자는 404. 성공 204는 본문 없음.")
    public void delete(@PathVariable String code, @PathVariable Long id) {
        service.delete(code, id);
    }
}
