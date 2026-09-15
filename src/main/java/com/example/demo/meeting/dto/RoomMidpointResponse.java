package com.example.demo.meeting.dto;

import com.example.demo.meeting.service.RoomService;
import com.example.demo.midpoint.dto.MidpointResponse;
import java.util.List;
import java.util.stream.IntStream;

/** 모임 추천에 계산 당시 참가자 식별 정보를 붙인다. 순수 계산 엔진·확인용 응답은 유지한다. */
public record RoomMidpointResponse(List<Member> participants, int examinedStations, int minGapSeconds,
                                   List<Candidate> candidates) {
    public record Member(Long participantId, String nickname, String station) {}
    public record Arrival(Long participantId, String nickname, String station, int seconds, String duration,
                          int transfers, int transferSeconds, int score) {}
    public record Candidate(int rank, String station, int worstScore, int worstSeconds, String worstDuration,
                            Arrival worst, int totalSeconds, int spreadSeconds, List<Arrival> arrivals) {}

    public static RoomMidpointResponse of(List<RoomService.Member> saved, MidpointResponse result) {
        var members = saved.stream().map(m -> new Member(m.id(),m.nickname(),m.station())).toList();
        // 계산기는 입력 순서와 중복을 유지한다. 이름·역을 키로 합치면 동명이인이 사라진다.
        var candidates = result.candidates().stream().map(c -> {
            var arrivals = IntStream.range(0,members.size())
                    .mapToObj(i -> arrival(members.get(i),c.arrivals().get(i))).toList();
            // 계산기는 점수·시간까지 동점이면 첫 참가자를 선택하므로 첫 동일 여정에 연결한다.
            int worstIndex = c.arrivals().indexOf(c.worst());
            return new Candidate(c.rank(),c.station(),c.worstScore(),c.worstSeconds(),c.worstDuration(),
                    arrivals.get(worstIndex),c.totalSeconds(),c.spreadSeconds(),arrivals);
        }).toList();
        return new RoomMidpointResponse(members,result.examinedStations(),result.minGapSeconds(),candidates);
    }
    private static Arrival arrival(Member member, MidpointResponse.ArrivalDto a) {
        return new Arrival(member.participantId(),member.nickname(),member.station(),a.seconds(),a.duration(),
                a.transfers(),a.transferSeconds(),a.score());
    }
}
