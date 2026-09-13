package com.example.demo.meeting.repository;

import com.example.demo.meeting.entity.Participant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 참가자 저장소.
 *
 * {@code findByRoomId} 는 별도 인덱스 없이 동작한다 —
 * {@code (room_id, nickname)} UNIQUE 의 leftmost prefix 로 커버된다.
 */
public interface ParticipantRepository extends JpaRepository<Participant, Long> {

    List<Participant> findByRoomIdOrderByIdAsc(Long roomId);

    /** 같은 방 안에서 닉네임 중복 확인. */
    boolean existsByRoomIdAndNickname(Long roomId, String nickname);

    long countByRoomId(Long roomId);

    /** 참가자 ID만 조회하지 않고 모임 소속까지 제한한다. */
    java.util.Optional<Participant> findByIdAndRoomId(Long id, Long roomId);
}
