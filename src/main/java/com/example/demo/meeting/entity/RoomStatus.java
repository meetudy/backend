package com.example.demo.meeting.entity;

/**
 * 모임의 상태.
 *
 * 설문 결과로 투표 기능이 제외되면서 상태가 둘만 남았다 (CLAUDE.md §1).
 * 원래는 OPEN → VOTING → CONFIRMED 였다.
 *
 * <b>{@code @Enumerated(EnumType.STRING)} 으로 매핑한다.</b> ORDINAL 은 절대 쓰지 않는다 —
 * 상수 순서를 바꾸거나 중간에 하나 끼워 넣는 순간 이미 저장된 행의 의미가 조용히 바뀐다.
 */
public enum RoomStatus {

    /** 참가자 입력을 받는 중. */
    OPEN,

    /** 장소가 확정됨. 더 이상 참가자를 받지 않는다. */
    CONFIRMED
}
