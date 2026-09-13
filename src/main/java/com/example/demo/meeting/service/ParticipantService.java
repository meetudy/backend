package com.example.demo.meeting.service;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.meeting.entity.Participant;
import com.example.demo.meeting.entity.RoomStatus;
import com.example.demo.meeting.repository.ParticipantRepository;
import com.example.demo.meeting.repository.RoomRepository;
import com.example.demo.subway.engine.StationIndex;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.Set;

/** 링크로 참가자 한 명을 추가한다. 모임 잠금으로 동시 추가의 실제 8명 상한을 보장한다. */
@Service
public class ParticipantService {
    private final RoomRepository rooms;
    private final ParticipantRepository participants;
    private final RoomExpirationPolicy expiration;
    private final Set<String> stations;
    private final TransactionTemplate addition;

    public ParticipantService(RoomRepository rooms, ParticipantRepository participants,
            RoomExpirationPolicy expiration, StationIndex index, PlatformTransactionManager manager) {
        this.rooms = rooms;
        this.participants = participants;
        this.expiration = expiration;
        this.stations = Set.copyOf(index.names()); // 검색 API가 반환하는 대표 이름만 저장한다.
        this.addition = new TransactionTemplate(manager);
        // 단건 저장은 새 트랜잭션에서 시작해 잠금 이전의 오래된 읽기 스냅샷을 물려받지 않는다.
        addition.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Added add(String code, Request request) {
        Request valid = validateInput(request);
        String nickname = valid.nickname();
        return addValidated(code, valid, nickname);
    }

    /** 단건·일괄 공통 입력 검증. 저장하거나 트랜잭션을 시작하지 않는다. */
    Request validateInput(Request request) {
        if (request == null || request.nickname() == null || request.nickname().isBlank()
                || request.station() == null || request.station().isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        }
        String nickname = request.nickname().strip();
        if (nickname.codePointCount(0, nickname.length()) > 30) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        }
        if (!stations.contains(request.station())) throw new BusinessException(ErrorCode.STATION_NOT_FOUND);
        return new Request(nickname, request.station());
    }

    private Added addValidated(String code, Request request, String nickname) {
        try {
            return addition.execute(tx -> {
                var room = rooms.findByCodeForUpdate(code)
                        .orElseThrow(() -> new BusinessException(ErrorCode.ROOM_NOT_FOUND));
                expiration.checkAccess(room);
                // 확정 후 편집은 정책이 정해질 때까지 열지 않는다.
                if (room.getStatus() != RoomStatus.OPEN) throw new BusinessException(ErrorCode.ROOM_NOT_OPEN);
                if (participants.countByRoomId(room.getId()) >= 8) throw new BusinessException(ErrorCode.ROOM_FULL);
                if (participants.existsByRoomIdAndNickname(room.getId(), nickname)) {
                    throw new BusinessException(ErrorCode.DUPLICATE_NICKNAME);
                }
                var saved = participants.saveAndFlush(Participant.create(room, nickname, request.station()));
                return new Added(saved.getId(), saved.getNickname(), saved.getStationName());
            });
        } catch (DataIntegrityViolationException error) {
            // 사전 검사는 안내용이며 DB UNIQUE가 최종 판정한다. 롤백이 끝난 뒤 오류를 번역한다.
            for (Throwable cause = error; cause != null; cause = cause.getCause()) {
                if (cause instanceof org.hibernate.exception.ConstraintViolationException violation) {
                    String constraint = violation.getConstraintName();
                    if (constraint != null && (constraint.equals("uk_participant_room_nickname")
                            || constraint.endsWith(".uk_participant_room_nickname"))) {
                        throw new BusinessException(ErrorCode.DUPLICATE_NICKNAME);
                    }
                }
            }
            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }
    }

    /** 추가와 동일한 모임 잠금을 잡고 소속 확인·삭제를 한 트랜잭션으로 수행한다. */
    public void delete(String code, Long id) {
        if (id == null || id <= 0) throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        addition.executeWithoutResult(tx -> {
            var room = rooms.findByCodeForUpdate(code)
                    .orElseThrow(() -> new BusinessException(ErrorCode.ROOM_NOT_FOUND));
            expiration.checkAccess(room);
            if (room.getStatus() != RoomStatus.OPEN) throw new BusinessException(ErrorCode.ROOM_NOT_OPEN);
            var participant = participants.findByIdAndRoomId(id, room.getId())
                    .orElseThrow(() -> new BusinessException(ErrorCode.PARTICIPANT_NOT_FOUND));
            participants.delete(participant);
        });
    }

    public record Request(String nickname, String station) {}
    public record Added(Long id, String nickname, String station) {}
}
