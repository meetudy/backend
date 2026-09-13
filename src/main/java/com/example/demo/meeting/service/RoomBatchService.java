package com.example.demo.meeting.service;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.meeting.entity.Participant;
import com.example.demo.meeting.entity.RoomStatus;
import com.example.demo.meeting.repository.ParticipantRepository;
import org.springframework.stereotype.Service;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.HashSet;

/** 대리 입력의 모임과 참가자 전원을 함께 생성한다. 부분 성공을 허용하지 않는다. */
@Service
public class RoomBatchService {
    private final RoomService rooms;
    private final ParticipantService validation;
    private final ParticipantRepository participants;
    public RoomBatchService(RoomService rooms, ParticipantService validation, ParticipantRepository participants) {
        this.rooms = rooms;
        this.validation = validation;
        this.participants = participants;
    }

    public Created create(Request request) {
        if (request == null || request.participants() == null
                || request.participants().size() < 3 || request.participants().size() > 8) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        }
        var entries = request.participants().stream().map(validation::validateInput).toList();
        var names = new HashSet<String>();
        for (var entry : entries) {
            if (!names.add(entry.nickname())) throw new BusinessException(ErrorCode.DUPLICATE_NICKNAME);
        }
        // 단건 add()는 독립 커밋하므로 호출하지 않는다. 모임 생성 트랜잭션 안에서 직접 저장한다.
        return rooms.createTogether(new RoomService.CreateRequest(request.title(), entries.size(), request.scheduledAt()), room -> {
            var members = entries.stream().map(entry -> {
                var saved = participants.saveAndFlush(Participant.create(room, entry.nickname(), entry.station()));
                return new ParticipantService.Added(saved.getId(), saved.getNickname(), saved.getStationName());
            }).toList();
            return new Created(room.getCode(), room.exposeHostTokenOnce(), room.getTitle(), entries.size(), members.size(),
                    room.getScheduledAt() == null ? null : room.getScheduledAt().atZone(ZoneId.of("Asia/Seoul")).toOffsetDateTime(),
                    room.getStatus(), room.getCreatedAt().atZone(ZoneId.of("Asia/Seoul")).toOffsetDateTime(), members);
        });
    }

    public record Request(String title, OffsetDateTime scheduledAt, List<ParticipantService.Request> participants) {}
    public record Created(String code, String hostToken, String title, int expectedParticipantCount,
            int participantCount, OffsetDateTime scheduledAt, RoomStatus status, OffsetDateTime createdAt,
            List<ParticipantService.Added> participants) {}
}
