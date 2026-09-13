package com.example.demo.meeting.service;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.meeting.entity.*;
import com.example.demo.meeting.repository.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import java.math.BigDecimal;
import java.time.*;
import java.util.List;

/** 모임 생성·조회. 요청/응답 record는 이 첫 단위에 함께 두고 엔티티 직접 노출을 막는다. */
@Service
public class RoomService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private final RoomRepository rooms;
    private final ParticipantRepository participants;
    private final TransactionTemplate creation;
    private final String storageTtl;
    private final RoomExpirationPolicy expiration;

    public RoomService(RoomRepository rooms, ParticipantRepository participants,
                       PlatformTransactionManager manager,
                       @Value("${app.room.storage-ttl:${ROOM_STORAGE_TTL:}}") String storageTtl,
                       RoomExpirationPolicy expiration) {
        this.rooms = rooms;
        this.participants = participants;
        this.storageTtl = storageTtl;
        this.expiration = expiration;
        this.creation = new TransactionTemplate(manager);
        // UNIQUE 위반으로 실패한 트랜잭션을 재사용하지 않도록 시도마다 새 트랜잭션을 연다.
        this.creation.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Created create(CreateRequest request) {
        return createTogether(request, room -> new Created(room.getCode(), room.exposeHostTokenOnce(), room.getTitle(),
                room.getExpectedParticipantCount(), 0, offset(room.getScheduledAt()),
                room.getStatus(), offset(room.getCreatedAt())));
    }

    /** 모임과 추가 저장 작업을 같은 트랜잭션에 둔다. 참가자 저장 실패도 모임까지 롤백한다. */
    <T> T createTogether(CreateRequest request, java.util.function.Function<Room, T> afterSave) {
        if (request == null || request.title() == null || request.title().isBlank()
                || request.title().length() > 100 || request.expectedParticipantCount() == null
                || request.expectedParticipantCount() < 3 || request.expectedParticipantCount() > 8) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "제목은 1~100자, 예상 인원은 3~8명이어야 한다");
        }
        Duration ttl;
        try {
            ttl = DurationStyle.detectAndParse(storageTtl);
            if (ttl.isNegative() || ttl.isZero()) throw new IllegalArgumentException();
            LocalDateTime end = LocalDateTime.now().plus(ttl);
            if (end.getYear() > 9999) throw new IllegalArgumentException();
        } catch (RuntimeException ex) {
            throw new BusinessException(ErrorCode.ROOM_CREATION_UNAVAILABLE, "모임 저장 기간 설정이 필요하다");
        }
        LocalDateTime scheduled = request.scheduledAt() == null ? null
                : request.scheduledAt().atZoneSameInstant(SEOUL).toLocalDateTime();
        if (scheduled != null && (scheduled.getYear() < 1000 || scheduled.getYear() > 9999)) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "모임 일시가 저장 가능한 범위를 벗어났다");
        }
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                return creation.execute(status -> {
                    Room room = rooms.saveAndFlush(Room.create(request.title().strip(),
                            request.expectedParticipantCount(), scheduled, ttl));
                    return afterSave.apply(room);
                });
            } catch (DataIntegrityViolationException ex) {
                if (isConstraint(ex, "uk_participant_room_nickname")) {
                    throw new BusinessException(ErrorCode.DUPLICATE_NICKNAME);
                }
                if (!isCodeCollision(ex)) throw new BusinessException(ErrorCode.INTERNAL_ERROR);
            }
        }
        throw new BusinessException(ErrorCode.ROOM_CREATION_UNAVAILABLE);
    }

    private static boolean isCodeCollision(Throwable error) {
        return isConstraint(error, "uk_room_code");
    }

    private static boolean isConstraint(Throwable error, String expected) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation) {
                String name = violation.getConstraintName();
                return name != null && (name.equals(expected) || name.endsWith("." + expected));
            }
        }
        return false;
    }

    /** 같은 조회 트랜잭션에서 읽고, 만료 차단이 활성화된 경우 참가자 조회 전에 검사한다. */
    @Transactional(readOnly = true)
    public Detail find(String code) {
        Room room = rooms.findByCode(code).orElseThrow(() -> new BusinessException(ErrorCode.ROOM_NOT_FOUND));
        expiration.checkAccess(room);
        var members = participants.findByRoomIdOrderByIdAsc(room.getId()).stream()
                .map(p -> new Member(p.getId(), p.getNickname(), p.getStationName())).toList();
        Confirmed confirmed = room.isConfirmed() ? new Confirmed(room.getConfirmedStation(),
                room.getConfirmedPlaceSource() == null ? null : new PlaceSnapshot(room.getConfirmedPlaceSource(),
                        room.getConfirmedPlaceSourceId(), room.getConfirmedPlaceName(), room.getConfirmedPlaceUrl(),
                        room.getConfirmedPlaceAddress(), room.getConfirmedPlaceLatitude(), room.getConfirmedPlaceLongitude()),
                offset(room.getConfirmedAt())) : null;
        return new Detail(room.getCode(), room.getTitle(), room.getExpectedParticipantCount(), members.size(),
                offset(room.getScheduledAt()), room.getStatus(), members, confirmed);
    }

    private static OffsetDateTime offset(LocalDateTime value) {
        return value == null ? null : value.atZone(SEOUL).toOffsetDateTime();
    }

    public record CreateRequest(String title, Integer expectedParticipantCount, OffsetDateTime scheduledAt) {}
    /** 토큰은 이 생성 전용 DTO에만 존재한다. */
    public record Created(String code, String hostToken, String title, int expectedParticipantCount,
                          int participantCount, OffsetDateTime scheduledAt, RoomStatus status, OffsetDateTime createdAt) {}
    /** 조회 타입에는 hostToken 필드 자체가 없으므로 조회 응답으로 유출되지 않는다. */
    public record Detail(String code, String title, int expectedParticipantCount, int participantCount,
                         OffsetDateTime scheduledAt, RoomStatus status, List<Member> participants, Confirmed confirmed) {}
    public record Member(Long id, String nickname, String station) {}
    public record Confirmed(String station, PlaceSnapshot place, OffsetDateTime confirmedAt) {}
    public record PlaceSnapshot(ConfirmedPlaceSource source, String sourceId, String name, String placeUrl,
                                String roadAddress, BigDecimal latitude, BigDecimal longitude) {}
}
