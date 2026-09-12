package com.example.demo.meeting.repository;

import com.example.demo.meeting.entity.Room;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 모임 저장소.
 *
 * <b>id 로 조회하는 메서드를 쓰지 않는다.</b> 외부에 노출되는 식별자는 {@code code} 이고,
 * 순번 id 를 URL 에 쓰면 남의 모임을 훑을 수 있다.
 */
public interface RoomRepository extends JpaRepository<Room, Long> {

    Optional<Room> findByCode(String code);

    /** 같은 모임의 인원 확인·저장을 직렬화한다. 트랜잭션이 끝날 때 잠금이 해제된다. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select r from Room r where r.code = :code")
    Optional<Room> findByCodeForUpdate(@org.springframework.data.repository.query.Param("code") String code);

    boolean existsByCode(String code);

    /** 만료된 방 정리용. {@code expires_at} 이 NOT NULL 이라 빠지는 방이 없다. */
    long deleteByExpiresAtLessThanEqual(LocalDateTime cutoff);
}
