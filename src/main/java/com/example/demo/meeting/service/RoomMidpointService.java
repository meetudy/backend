package com.example.demo.meeting.service;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.meeting.dto.RoomMidpointResponse;
import com.example.demo.midpoint.service.MidpointService;
import org.springframework.stereotype.Service;

/** 저장된 참가자 목록을 기존 메모리 계산에 연결한다. 추천 결과는 저장하지 않는다. */
@Service
public class RoomMidpointService {
    private final RoomService rooms;
    private final MidpointService midpoints;

    public RoomMidpointService(RoomService rooms, MidpointService midpoints) {
        this.rooms = rooms;
        this.midpoints = midpoints;
    }

    public RoomMidpointResponse find(String code, int limit, int minGapSeconds) {
        // 기존 조회의 모임 존재·만료 검사와 읽기 트랜잭션을 재사용한다.
        var room = rooms.find(code);
        var stations = room.participants().stream().map(RoomService.Member::station).toList();
        if (stations.size() < 3) {
            throw new BusinessException(ErrorCode.NOT_ENOUGH_PARTICIPANTS);
        }
        // 중복 출발역도 한 사람씩 유지한다. 예상 인원은 추천 조건이 아니다.
        return RoomMidpointResponse.of(room.participants(), midpoints.find(stations, limit, minGapSeconds));
    }
}
