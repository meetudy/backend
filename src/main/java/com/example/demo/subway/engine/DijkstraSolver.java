package com.example.demo.subway.engine;

import java.util.Arrays;
import java.util.Comparator;
import java.util.PriorityQueue;

/**
 * 단일 출발지 최단경로. 방향 그래프, 음수 간선 없음 → 다익스트라.
 *
 * 핵심 설계: "무엇을 최소화하는가"와 "무엇을 보고할 것인가"를 분리했다.
 *
 *   cost      = CostModel 이 매긴 비용 (환승은 배수·고정분이 얹힌다)   ← 최소화 대상
 *   seconds   = 그 경로의 실제 소요 초                              ← 사용자에게 보여줄 값
 *   transfers = 그 경로의 환승 횟수                                 ← 채점·필터링용
 *
 * 페널티를 시간에 섞어버리면 "38분"이라고 표시할 진짜 숫자가 사라진다.
 * 페널티는 어디까지나 "어느 경로를 고를까"의 기준이지 실제 소요시간이 아니다.
 *
 * CostModel.PURE_TIME 이면 순수 최단시간 경로가 된다.
 *
 * 순수 Java. Spring/JPA/Lombok import 금지 (CLAUDE.md §3-2).
 */
public final class DijkstraSolver {

    /** 도달 불가. int 최대값이라 여기에 뭘 더하면 오버플로 — 반드시 검사하고 쓸 것. */
    public static final int UNREACHABLE = Integer.MAX_VALUE;

    private DijkstraSolver() {}

    /**
     * @param cost            index i 까지의 최소 비용 (가산분 포함)
     * @param seconds         그 비용을 달성한 경로의 실제 소요 초 (승차 + 환승)
     * @param transferSeconds 그중 환승에 쓴 초. seconds - transferSeconds = 승차 시간.
     * @param transfers       그 경로의 환승 횟수
     */
    public record Result(int[] cost, int[] seconds, int[] transferSeconds, int[] transfers) {
        public boolean reachable(int i) { return cost[i] != UNREACHABLE; }
    }

    /** 출발지 하나. */
    public static Result solve(SubwayGraph graph, int source, CostModel model) {
        return solve(graph, new int[]{source}, model);
    }

    /**
     * 출발지 여러 개(multi-source). 전부 거리 0 에서 동시에 출발한다.
     *
     * 왜 필요한가 — 사용자가 "강남에서 출발"이라고 하면 2호선 승강장이든 신분당선 승강장이든
     * 상관없다. 승강장 하나로 못 박으면 반대쪽으로 가는 게 빠른 경우에 엉뚱하게 환승이 한 번 붙는다.
     * 역의 모든 노드를 출발점으로 두면 유리한 쪽이 저절로 잡힌다.
     * (역 안에서의 도보 이동 시간은 무시한다는 가정이 들어간다.)
     */
    public static Result solve(SubwayGraph graph, int[] sources, CostModel model) {
        if (sources.length == 0) {
            throw new IllegalArgumentException("출발지가 없다");
        }
        int n = graph.size();
        int[] cost = new int[n];
        int[] seconds = new int[n];
        int[] transferSeconds = new int[n];
        int[] transfers = new int[n];
        boolean[] settled = new boolean[n];
        Arrays.fill(cost, UNREACHABLE);
        Arrays.fill(seconds, UNREACHABLE);
        Arrays.fill(transferSeconds, UNREACHABLE);
        Arrays.fill(transfers, UNREACHABLE);

        // [cost, transfers, node] — 비용이 같으면 환승이 적은 쪽을 먼저 확정한다.
        // 같은 비용에 도달하는 경로가 여러 개일 때 결과가 실행마다 달라지지 않게 하려는 것.
        PriorityQueue<int[]> queue = new PriorityQueue<>(
                Comparator.<int[]>comparingInt(a -> a[0]).thenComparingInt(a -> a[1]));
        for (int source : sources) {
            cost[source] = 0;
            seconds[source] = 0;
            transferSeconds[source] = 0;
            transfers[source] = 0;
            queue.add(new int[]{0, 0, source});
        }

        while (!queue.isEmpty()) {
            int[] current = queue.poll();
            int u = current[2];
            // 이미 확정된 노드는 건너뛴다. 갱신할 때마다 새로 넣기 때문에
            // 큐에는 낡은 항목이 남아 있다 (decrease-key 대신 쓰는 표준 방법).
            if (settled[u]) continue;
            settled[u] = true;

            for (SubwayGraph.Edge e : graph.edgesFrom(u)) {
                int v = e.to();
                if (settled[v]) continue;
                int nextCost = cost[u] + model.edgeCost(e.seconds(), e.transfer());
                int nextSeconds = seconds[u] + e.seconds();
                int nextTransferSeconds = transferSeconds[u] + (e.transfer() ? e.seconds() : 0);
                int nextTransfers = transfers[u] + (e.transfer() ? 1 : 0);

                boolean better = nextCost < cost[v]
                        || (nextCost == cost[v] && nextTransfers < transfers[v]);
                if (better) {
                    cost[v] = nextCost;
                    seconds[v] = nextSeconds;
                    transferSeconds[v] = nextTransferSeconds;
                    transfers[v] = nextTransfers;
                    queue.add(new int[]{nextCost, nextTransfers, v});
                }
            }
        }
        return new Result(cost, seconds, transferSeconds, transfers);
    }
}
