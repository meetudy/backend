package com.example.demo.meeting.repository;

import com.example.demo.meeting.entity.Participant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 참가자 저장소.
 *
 * 모임별 조회·정렬은 V15의 (room_id, id) 인덱스를 사용한다. 닉네임 중복은 허용한다.
 */
public interface ParticipantRepository extends JpaRepository<Participant, Long> {

    List<Participant> findByRoomIdOrderByIdAsc(Long roomId);

    long countByRoomId(Long roomId);

    /** 참가자 ID만 조회하지 않고 모임 소속까지 제한한다. */
    java.util.Optional<Participant> findByIdAndRoomId(Long id, Long roomId);
}
