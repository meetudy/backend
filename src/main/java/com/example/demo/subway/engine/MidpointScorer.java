package com.example.demo.subway.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 중간지점 채점기 — minimax.
 *
 * "가장 오래 걸리는 사람의 점수"가 최소인 역을 찾는다.
 *
 * 설계상 지킨 것 세 가지:
 *
 * 1. <b>역 단위로 평가한다.</b> 참가자마다 그 역의 승강장 중 자기에게 유리한 곳을 고른다.
 *    승강장별로 따로 세면 "전원이 같은 승강장에 도착하라"는 없는 조건이 생긴다.
 *
 * 2. <b>최악은 사람 하나다.</b> 시간·환승·점수를 각각 max 로 뽑으면 서로 다른 사람의 값이 섞여서
 *    "95분 걸리고 환승 2번"처럼 실존하지 않는 여정이 만들어진다.
 *    {@link Candidate#worst()} 는 <b>실제 한 사람의</b> 도착 기록이다.
 *
 * 3. <b>동점은 합계로 가른다.</b> minimax 는 최악 한 명만 보므로 최악이 같으면 우열을 못 가린다.
 *    나머지 사람들의 시간 합이 작은 쪽을 위로 올린다.
 *
 * 순수 Java. Spring/JPA/Lombok import 금지 (CLAUDE.md §3-2).
 */
public final class MidpointScorer {

    private MidpointScorer() {
    }

    /**
     * 참가자 한 명이 후보 역에 도착하는 기록.
     *
     * @param score 정렬에 쓰는 값. CostModel 이 매긴 비용이며 실제 시간이 아니다.
     */
    public record Arrival(String participant, int seconds, int transferSeconds,
                          int transfers, int score) {
        /** 실제로 열차에 앉아 있는 시간. */
        public int rideSeconds() { return seconds - transferSeconds; }
    }

    /**
     * @param worstScore    최악 참가자의 점수. 정렬 1순위.
     * @param worst         그 최악 참가자의 도착 기록 (한 사람의 실제 여정)
     * @param totalSeconds  전원 소요시간 합. 정렬 2순위(동점 처리).
     * @param spreadSeconds 최장 - 최단. 공정성 참고값.
     */
    public record Candidate(String station, int worstScore, Arrival worst,
                            int totalSeconds, int spreadSeconds, List<Arrival> arrivals) {}

    /**
     * <b>실험 전용.</b> 요청마다 참가자 수만큼 다익스트라를 돌린다.
     *
     * 운영 경로는 {@link #rank(ShortestPathTable, List)} 다 — 요청마다 다익스트라를 돌리는 것은
     * 금지되어 있다 (CLAUDE.md §5). 이 메서드가 남아 있는 이유는 §9-2/9-3 실험이
     * <b>CostModel 을 여러 개 비교</b>하기 때문이다. 모델이 바뀌면 최단경로 자체가 달라져서
     * 표를 새로 지어야 하는데(question.md Q11), 실험에서는 그때그때 푸는 편이 간단하다.
     *
     * 두 경로가 같은 답을 내는지는 {@code MidpointScorerAgreementTest} 가 대조한다.
     *
     * @param model 환승을 어떻게 비싸게 칠 것인가. {@link CostModel#PURE_TIME} 이면 순수 최단시간.
     */
    public static List<Candidate> rank(SubwayGraph graph, StationIndex index,
                                       List<String> participants, CostModel model) {
        if (participants.isEmpty()) {
            throw new IllegalArgumentException("참가자가 없다");
        }
        List<DijkstraSolver.Result> results = new ArrayList<>(participants.size());
        for (String p : participants) {
            // multi-source: 출발역도 승강장을 못 박지 않는다.
            results.add(DijkstraSolver.solve(graph, index.nodesOf(p), model));
        }

        List<Candidate> candidates = new ArrayList<>(index.size());
        for (String station : index.names()) {
            int[] nodes = index.nodesOf(station);
            List<Arrival> arrivals = new ArrayList<>(participants.size());
            for (int p = 0; p < participants.size(); p++) {
                DijkstraSolver.Result r = results.get(p);
                int best = -1;
                for (int node : nodes) {
                    if (best < 0 || r.cost()[node] < r.cost()[best]) best = node;
                }
                arrivals.add(new Arrival(participants.get(p), r.seconds()[best],
                        r.transferSeconds()[best], r.transfers()[best], r.cost()[best]));
            }
            candidates.add(summarize(station, arrivals));
        }

        candidates.sort(Comparator
                .comparingInt(Candidate::worstScore)        // 1순위: 최악을 최소화
                .thenComparingInt(Candidate::totalSeconds)  // 2순위: 동점이면 합계가 작은 쪽
                .thenComparing(Candidate::station));        // 3순위: 이름순 (결과 고정용)
        return candidates;
    }

    /**
     * 상위 N개를 뽑되, 서로 너무 가까운 역은 건너뛴다.
     *
     * 왜 필요한가 — 그냥 상위 3개를 주면 "회현 · 명동 · 서울역"처럼
     * <b>걸어서 갈 수 있는 세 곳</b>이 나온다. 사용자 입장에서는 선택지가 하나뿐인 셈이다.
     * 점수가 좋은 역 주변은 당연히 점수가 좋으므로 자연히 뭉친다.
     *
     * @param minSeparationSeconds 이미 뽑힌 역에서 이 시간 이내면 건너뛴다
     */
    public static List<Candidate> topDistinct(SubwayGraph graph, StationIndex index,
                                              List<Candidate> ranked, int count,
                                              int minSeparationSeconds) {
        List<Candidate> picked = new ArrayList<>(count);
        List<int[]> pickedDistances = new ArrayList<>(count);
        for (Candidate c : ranked) {
            if (picked.size() == count) break;
            boolean tooClose = false;
            for (int[] dist : pickedDistances) {
                int nearest = Integer.MAX_VALUE;
                for (int node : index.nodesOf(c.station())) nearest = Math.min(nearest, dist[node]);
                if (nearest < minSeparationSeconds) {
                    tooClose = true;
                    break;
                }
            }
            if (tooClose) continue;
            picked.add(c);
            // 뽑은 역에서 다른 역까지의 거리. 최대 count 번만 도니 비용은 무시할 만하다.
            pickedDistances.add(DijkstraSolver
                    .solve(graph, index.nodesOf(c.station()), CostModel.PURE_TIME).cost());
        }
        return picked;
    }

    /**
     * <b>운영 경로.</b> 부팅 때 지어둔 표를 읽기만 한다 — 다익스트라를 돌리지 않는다 (§5).
     *
     * 표가 이미 <b>역 단위</b>이므로 승강장 중에서 고르는 일이 여기 없다.
     * 그 접는 작업은 {@link ShortestPathTable#build} 가 한 번만 해뒀다 (§3-6).
     *
     * 환승 페널티는 표에 이미 박혀 있다. 다른 CostModel 로 채점하려면 표를 새로 지어야 한다(Q11).
     */
    public static List<Candidate> rank(ShortestPathTable table, List<String> participants) {
        if (participants.isEmpty()) {
            throw new IllegalArgumentException("참가자가 없다");
        }
        int[] from = new int[participants.size()];
        for (int i = 0; i < from.length; i++) {
            from[i] = table.indexOf(participants.get(i));
            if (from[i] < 0) {
                // 순수 Java 라 우리 BusinessException 을 모른다. 의미 있는 예외로 바꾸는 건 호출부 몫.
                throw new IllegalArgumentException("그런 역이 없다: " + participants.get(i));
            }
        }

        List<Candidate> candidates = new ArrayList<>(table.size());
        for (int b = 0; b < table.size(); b++) {
            List<Arrival> arrivals = new ArrayList<>(participants.size());
            for (int i = 0; i < from.length; i++) {
                int a = from[i];
                arrivals.add(new Arrival(participants.get(i),
                        table.seconds(a, b), table.transferSeconds(a, b),
                        table.transfers(a, b), table.cost(a, b)));
            }
            candidates.add(summarize(table.stationNames().get(b), arrivals));
        }

        candidates.sort(Comparator
                .comparingInt(Candidate::worstScore)        // 1순위: 최악을 최소화
                .thenComparingInt(Candidate::totalSeconds)  // 2순위: 동점이면 합계가 작은 쪽
                .thenComparing(Candidate::station));        // 3순위: 이름순 (결과 고정용)
        return candidates;
    }

    /**
     * 상위 N개를 뽑되 서로 너무 가까운 역은 건너뛴다. 표 기반 — 다익스트라 없음.
     *
     * 거리 기준으로 {@code cost} 가 아니라 <b>{@code seconds}(실제 시간)</b> 를 쓴다.
     * "두 후보가 서로 얼마나 떨어져 있나"는 환승을 얼마나 싫어하는지와 무관한 물리적 질문이다.
     *
     * (엄밀히는 비용 최적 경로의 실제 시간이라 순수 최단시간보다 조금 길 수 있다.
     *  후보를 걸러내는 heuristic 이라 그 정도 오차는 문제가 되지 않는다.)
     *
     * @param minSeparationSeconds 이미 뽑힌 역에서 이 시간 이내면 건너뛴다. §9-4 미확정(8분 잠정).
     */
    public static List<Candidate> topDistinct(ShortestPathTable table, List<Candidate> ranked,
                                              int count, int minSeparationSeconds) {
        List<Candidate> picked = new ArrayList<>(count);
        List<Integer> pickedIndexes = new ArrayList<>(count);
        for (Candidate c : ranked) {
            if (picked.size() == count) break;
            int index = table.indexOf(c.station());
            boolean tooClose = false;
            for (int already : pickedIndexes) {
                // 방향이 있는 그래프라 두 방향이 다르다. 가까운 쪽으로 판단한다.
                int gap = Math.min(table.seconds(already, index), table.seconds(index, already));
                if (gap < minSeparationSeconds) {
                    tooClose = true;
                    break;
                }
            }
            if (tooClose) continue;
            picked.add(c);
            pickedIndexes.add(index);
        }
        return picked;
    }

    private static Candidate summarize(String station, List<Arrival> arrivals) {
        Arrival worst = arrivals.get(0);
        int total = 0;
        int minSeconds = Integer.MAX_VALUE;
        int maxSeconds = 0;
        for (Arrival a : arrivals) {
            // 점수가 같으면 실제로 더 오래 걸린 사람을 최악으로 본다.
            if (a.score() > worst.score()
                    || (a.score() == worst.score() && a.seconds() > worst.seconds())) {
                worst = a;
            }
            total += a.seconds();
            minSeconds = Math.min(minSeconds, a.seconds());
            maxSeconds = Math.max(maxSeconds, a.seconds());
        }
        return new Candidate(station, worst.score(), worst, total,
                maxSeconds - minSeconds, List.copyOf(arrivals));
    }
}
