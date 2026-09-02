package com.example.demo.meeting.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 참가자 = <b>한 명분의 출발지 정보</b>. "접속한 사람"과 같지 않다.
 *
 * <h3>대리 입력 — "누가 넣었나"를 저장하지 않는다</h3>
 * 전원이 접속해야 하면 이탈 위험이 크다는 설문 결과가 있어서, 한 사람이 여러 명을
 * 대신 넣을 수 있게 했다. 그러면 "이 참가자를 누가 넣었나"는 MVP 에서 의미가 없다 —
 * 방에 참가자를 추가할 수 있다는 것만으로 대리 입력이 성립한다.
 *
 * <h3>논리적으로는 약한 엔티티다</h3>
 * 방 없이 존재할 수 없고 {@code nickname} 도 방 안에서만 유일하다.
 * 즉 식별자가 {@code (room, nickname)} 이다. 물리적으로는 편의상 대리키 {@code id} 를 뒀다.
 *
 * <h3>왜 {@code @ManyToOne} 인가 — StationEdge 와 다르게 간 이유</h3>
 * {@code StationEdge} 는 FK 를 {@code Integer} 컬럼으로 뒀다. 1,900행을 한꺼번에 읽는
 * 부팅 전용 테이블이라 연관관계 매핑이 N+1 만 부르고 얻는 게 없었기 때문이다.
 * 여기는 다르다 — 방 하나당 참가자가 3~6명이고, 참가자에서 방을 되짚는 일이 실제로 있다.
 * 단 {@code LAZY} 다. 참가자 목록만 필요할 때 방을 같이 읽어올 이유가 없다.
 */
@Entity
@Table(name = "participant")
public class Participant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false)
    private Room room;

    @Column(name = "nickname", nullable = false, length = 30)
    private String nickname;

    /**
     * 출발역. <b>{@code StationIndex} 가 만든 이름과 정확히 같아야 한다.</b>
     * 동명이역은 {@code 양평(5호선)} 처럼 노선 접미사가 붙는다 (question.md Q18).
     * FK 가 아니다 — 참조할 "역" 테이블이 존재하지 않는다.
     */
    @Column(name = "station_name", nullable = false, length = 50)
    private String stationName;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected Participant() {
    }

    public static Participant create(Room room, String nickname, String stationName) {
        Participant p = new Participant();
        p.room = room;
        p.nickname = nickname;
        p.stationName = stationName;
        p.createdAt = LocalDateTime.now();
        return p;
    }

    public Long getId()                 { return id; }
    public Room getRoom()               { return room; }
    public String getNickname()         { return nickname; }
    public String getStationName()      { return stationName; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
