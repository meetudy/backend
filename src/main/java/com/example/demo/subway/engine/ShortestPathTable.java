package com.example.demo.subway.engine;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 전 역 쌍 최단경로 표 (APSP). 부팅 시 한 번 짓고, 이후에는 O(1) 조회만 한다.
 *
 * <h3>왜 노드가 아니라 역 단위인가</h3>
 * 그래프는 (역, 노선) 노드로 쪼개져 있지만 <b>채점은 역 단위</b>다 (CLAUDE.md §3-6).
 * 그 접는 작업을 조회할 때마다 하지 않고 <b>지을 때 한 번</b> 해서 넣어둔다.
 * <pre>
 *   d_역(A, B) = min { d_노드(a, b) | a ∈ A 의 노드, b ∈ B 의 노드 }
 * </pre>
 * 출발 쪽 min 은 multi-source 다익스트라가 알아서 준다(모든 출발 노드를 0 에서 동시에 출발).
 * 도착 쪽 min 만 여기서 접는다.
 *
 * <h3>층이 왜 네 개인가</h3>
 * <pre>
 *   cost            CostModel 이 매긴 비용 — 순위를 매기는 값
 *   seconds         그 경로의 실제 소요 초 — 사용자에게 "38분"이라고 보여줄 값
 *   transferSeconds 그중 환승에 쓴 초 — 동점 처리 기준 후보 (§9-3 선택지 2)
 *   transfers       환승 횟수 — hard filter 후보 (§9-3 선택지 4)
 * </pre>
 *
 * <h3>주의: 층마다 따로 min 을 뜨면 안 된다</h3>
 * {@code cost} 로 최소인 승강장을 <b>먼저 고르고</b>, 그 승강장의 나머지 값을 읽는다.
 * 층마다 독립적으로 min 을 뜨면 서로 다른 승강장의 값이 섞여서
 * "30분 걸리는데 환승 0회" 같은 <b>실존하지 않는 여정</b>이 만들어진다.
 * §3-7 이 사람 단위로 경고한 그 버그가 승강장 단위로 똑같이 난다.
 *
 * <h3>CostModel 이 인자인 이유</h3>
 * 환승 페널티는 채점이 아니라 <b>경로 선택</b>을 바꾼다. 표를 짓는 시점에 이미 들어가야 하고,
 * 모델이 바뀌면 표를 새로 지어야 한다 (question.md Q11).
 * 그래서 상수로 박지 않고 인자로 받는다 — §9-2 의 배수가 아직 팀 미확정이기도 하다.
 *
 * 순수 Java. Spring/JPA/Lombok import 금지 (CLAUDE.md §3-2).
 */
public final class ShortestPathTable {

    /** 도달 불가. 배열에 -1 로 저장한다. 나머지 값은 전부 0 이상이라 헷갈릴 일이 없다. */
    private static final short NONE = -1;

    private final List<String> stationNames;
    private final Map<String, Integer> nameToIndex;

    // short 을 쓰는 이유: 658² = 432,964 칸이 층마다 생긴다.
    // short 3층 + byte 1층 = 칸당 7바이트 → 약 3.0MB. int 로 하면 6.9MB.
    // 둘 다 감당 가능하지만, 작을수록 CPU 캐시에 더 많이 들어간다.
    private final short[][] cost;
    private final short[][] seconds;
    private final short[][] transferSeconds;
    private final byte[][] transfers;

    private final CostModel model;
    private final int unreachablePairs;

    private ShortestPathTable(List<String> stationNames, Map<String, Integer> nameToIndex,
                              short[][] cost, short[][] seconds, short[][] transferSeconds,
                              byte[][] transfers, CostModel model, int unreachablePairs) {
        this.stationNames = stationNames;
        this.nameToIndex = nameToIndex;
        this.cost = cost;
        this.seconds = seconds;
        this.transferSeconds = transferSeconds;
        this.transfers = transfers;
        this.model = model;
        this.unreachablePairs = unreachablePairs;
    }

    /**
     * 역마다 multi-source 다익스트라를 한 번씩 돌려 표를 채운다.
     *
     * Floyd-Warshall 이 아니라 다익스트라 × N 인 이유는 그래프가 희소하기 때문이다.
     * 간선이 1,900 개인데 801² = 64만 칸 중 0.3% 만 찼다.
     * Floyd-Warshall 은 O(V³) 로 빈 칸까지 전부 훑는다.
     */
    public static ShortestPathTable build(SubwayGraph graph, StationIndex index, CostModel model) {
        List<String> names = index.names();
        int n = names.size();

        short[][] cost = new short[n][n];
        short[][] seconds = new short[n][n];
        short[][] transferSeconds = new short[n][n];
        byte[][] transfers = new byte[n][n];

        Map<String, Integer> nameToIndex = new HashMap<>(n * 2);
        for (int i = 0; i < n; i++) {
            nameToIndex.put(names.get(i), i);
        }

        // 도착 역별 노드 목록을 미리 뽑아둔다. 안쪽 루프에서 658번 × 658번 다시 찾지 않으려고.
        int[][] nodesOf = new int[n][];
        for (int i = 0; i < n; i++) {
            nodesOf[i] = index.nodesOf(names.get(i));
        }

        int unreachable = 0;
        for (int a = 0; a < n; a++) {
            // 출발 역의 모든 승강장에서 동시에 출발한다 (§3-6).
            DijkstraSolver.Result result = DijkstraSolver.solve(graph, nodesOf[a], model);
            int[] rc = result.cost();
            int[] rs = result.seconds();
            int[] rts = result.transferSeconds();
            int[] rt = result.transfers();

            for (int b = 0; b < n; b++) {
                // ── 도착 역의 승강장 중 하나를 고른다. 고른 뒤 그 하나에서 네 값을 전부 읽는다. ──
                int best = -1;
                for (int node : nodesOf[b]) {
                    if (!result.reachable(node)) continue;
                    if (best < 0
                            || rc[node] < rc[best]
                            // 비용이 같으면 환승이 적은 쪽. DijkstraSolver 의 동점 규칙과 맞춘다.
                            || (rc[node] == rc[best] && rt[node] < rt[best])) {
                        best = node;
                    }
                }
                if (best < 0) {
                    cost[a][b] = NONE;
                    seconds[a][b] = NONE;
                    transferSeconds[a][b] = NONE;
                    transfers[a][b] = (byte) NONE;
                    unreachable++;
                    continue;
                }
                String pair = names.get(a) + " → " + names.get(b);
                cost[a][b] = toShort(rc[best], "cost", pair);
                seconds[a][b] = toShort(rs[best], "seconds", pair);
                transferSeconds[a][b] = toShort(rts[best], "transferSeconds", pair);
                transfers[a][b] = toByte(rt[best], pair);
            }
        }
        return new ShortestPathTable(names, Map.copyOf(nameToIndex),
                cost, seconds, transferSeconds, transfers, model, unreachable);
    }

    // 조용히 잘리면 "3분 걸리는 부산행" 같은 값이 나온다. 터지는 편이 낫다.
    private static short toShort(int value, String layer, String pair) {
        if (value > Short.MAX_VALUE) {
            throw new IllegalStateException(
                    "short 범위를 넘었다 — " + layer + "=" + value + " (" + pair + "). int 로 넓혀야 한다.");
        }
        return (short) value;
    }

    private static byte toByte(int value, String pair) {
        if (value > Byte.MAX_VALUE) {
            throw new IllegalStateException("환승 횟수가 byte 범위를 넘었다: " + value + " (" + pair + ")");
        }
        return (byte) value;
    }

    public int size()                  { return stationNames.size(); }
    public List<String> stationNames() { return stationNames; }
    public CostModel model()           { return model; }

    /** 지을 때 발견한 도달 불가 쌍 수. 정상이면 0 이다 — 부팅 로그에서 확인용. */
    public int unreachablePairs()      { return unreachablePairs; }

    /** 없으면 -1. 예외로 바꾸는 건 호출부의 몫이다 (SubwayGraph.indexOf 와 같은 규칙). */
    public int indexOf(String stationName) {
        return nameToIndex.getOrDefault(stationName, -1);
    }

    public boolean reachable(int from, int to) { return cost[from][to] != NONE; }

    /** 순위를 매기는 값. 환승 페널티가 들어가 있어 실제 시간이 아니다. */
    public int cost(int from, int to)            { return cost[from][to]; }

    /** 사용자에게 보여줄 실제 소요 초. */
    public int seconds(int from, int to)         { return seconds[from][to]; }

    public int transferSeconds(int from, int to) { return transferSeconds[from][to]; }

    public int transfers(int from, int to)       { return transfers[from][to]; }
}
