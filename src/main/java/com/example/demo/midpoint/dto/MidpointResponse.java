package com.example.demo.midpoint.dto;

import com.example.demo.subway.engine.MidpointScorer;

import java.util.List;

/**
 * 중간지점 추천 결과.
 *
 * <b>{@code arrivals} 를 통째로 담는 이유</b> — CLAUDE.md §3-7.
 * 시간·환승·점수를 각각 max 로 뽑으면 서로 다른 사람의 값이 섞여
 * "95분 걸리고 환승 2번" 같은 <b>실존하지 않는 여정</b>이 만들어진다.
 * 그래서 {@code worst} 는 <b>실제 한 사람</b>의 기록이고, 검증하고 싶으면
 * {@code arrivals} 에서 그 사람을 찾아 대조할 수 있게 했다.
 */
public record MidpointResponse(
        List<String> participants,
        int examinedStations,
        int minGapSeconds,
        List<CandidateDto> candidates
) {

    /**
     * @param worstScore   <b>정렬 기준.</b> 최악 참가자의 비용(환승 페널티 포함). 실제 시간이 아니다.
     * @param worst        최악 참가자 한 명의 실제 여정
     * @param totalSeconds 전원 소요시간 합. 동점 처리 기준이자 §9-3 논의의 핵심 숫자
     * @param spreadSeconds 최장 - 최단. 공정성 참고값
     *
     * <b>worstScore 를 반드시 함께 내보낸다.</b> 이게 없으면
     * "1위인데 최악 시간이 2위보다 길다" 같은 설명 불가능한 응답이 된다 —
     * 환승 0회 후보가 환승 1회보다 실제로는 느려도 비용은 쌀 수 있기 때문이다.
     * <b>정렬한 값을 숨기면 순위가 거짓말처럼 보인다.</b>
     */
    public record CandidateDto(
            int rank,
            String station,
            int worstScore,
            int worstSeconds,
            String worstDuration,
            ArrivalDto worst,
            int totalSeconds,
            int spreadSeconds,
            List<ArrivalDto> arrivals
    ) {}

    /** @param score 이 참가자의 비용(환승 페널티 포함). seconds 와 다르면 환승을 했다는 뜻이다. */
    public record ArrivalDto(
            String participant,
            int seconds,
            String duration,
            int transfers,
            int transferSeconds,
            int score
    ) {}

    public static MidpointResponse of(List<String> participants, int examinedStations,
                                      int minGapSeconds, List<MidpointScorer.Candidate> picked) {
        List<CandidateDto> candidates = new java.util.ArrayList<>(picked.size());
        for (int i = 0; i < picked.size(); i++) {
            MidpointScorer.Candidate c = picked.get(i);
            candidates.add(new CandidateDto(
                    i + 1,
                    c.station(),
                    c.worstScore(),
                    c.worst().seconds(),
                    duration(c.worst().seconds()),
                    arrival(c.worst()),
                    c.totalSeconds(),
                    c.spreadSeconds(),
                    c.arrivals().stream().map(MidpointResponse::arrival).toList()));
        }
        return new MidpointResponse(participants, examinedStations, minGapSeconds, candidates);
    }

    private static ArrivalDto arrival(MidpointScorer.Arrival a) {
        return new ArrivalDto(a.participant(), a.seconds(), duration(a.seconds()),
                a.transfers(), a.transferSeconds(), a.score());
    }

    private static String duration(int seconds) {
        return seconds / 60 + "분 " + seconds % 60 + "초";
    }
}
