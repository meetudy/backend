package com.example.demo.subway.engine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 전 역 쌍 속성 테스트. 실측값이 필요 없다 — 그래프 자체가 만족해야 하는 성질만 본다.
 *
 * <b>대칭성은 쓰지 않는다.</b> 방향 그래프이고 상·하행 소요시간이 다른 간선이 실제로 있어서
 * 대칭성은 애초에 성립하지 않는다 (CLAUDE.md §3-2, M3). 대신 <b>전치 그래프 일관성</b>을 쓴다.
 */
class SubwayPropertyTest {

    private static final CostModel MODEL = new CostModel(1.5, 120);

    private static SubwayGraph graph;
    private static StationIndex index;
    private static ShortestPathTable table;

    private static void load() {
        if (table != null) return;
        graph = SqlGraphLoader.load();
        index = StationIndex.of(graph);
        table = ShortestPathTable.build(graph, index, MODEL);
    }

    @Test
    @DisplayName("d(a,a) == 0, 그리고 모든 쌍이 도달 가능하다")
    void selfZeroAndFullyConnected() {
        load();
        int unreachable = 0;
        for (int a = 0; a < table.size(); a++) {
            assertEquals(0, table.cost(a, a), table.stationNames().get(a) + " 자기 자신");
            for (int b = 0; b < table.size(); b++) {
                if (!table.reachable(a, b)) unreachable++;
            }
        }
        // 연결 컴포넌트가 1개라는 것과 같은 말이다. 0 이 아니면 ETL 이 바뀐 것.
        assertEquals(0, unreachable, "도달 불가 쌍");
    }

    @Test
    @DisplayName("전치 그래프 일관성 — d_G(a,b) == d_G^T(b,a)")
    void transposeConsistency() {
        load();
        ShortestPathTable transposed = ShortestPathTable.build(transpose(graph), index, MODEL);

        int checked = 0;
        for (int a = 0; a < table.size(); a++) {
            for (int b = 0; b < table.size(); b++) {
                // 인덱스를 뒤집는 버그가 있으면 여기서 터진다.
                assertEquals(table.cost(a, b), transposed.cost(b, a),
                        () -> "전치 불일치");
                checked++;
            }
        }
        System.out.printf("전치 일관성: %,d 쌍 확인%n", checked);
    }

    @Test
    @DisplayName("최대 거리가 short 범위 안에 있다")
    void fitsInShort() {
        load();
        int maxCost = 0, maxSeconds = 0, maxTransfers = 0;
        for (int a = 0; a < table.size(); a++) {
            for (int b = 0; b < table.size(); b++) {
                maxCost = Math.max(maxCost, table.cost(a, b));
                maxSeconds = Math.max(maxSeconds, table.seconds(a, b));
                maxTransfers = Math.max(maxTransfers, table.transfers(a, b));
            }
        }
        System.out.printf("최대 비용 %,d초 / 최대 실제 %,d초(%d분) / 최대 환승 %d회  (short 상한 %,d)%n",
                maxCost, maxSeconds, maxSeconds / 60, maxTransfers, Short.MAX_VALUE);
        assertTrue(maxCost < Short.MAX_VALUE, "비용이 short 를 넘는다: " + maxCost);
        assertTrue(maxTransfers < Byte.MAX_VALUE, "환승 횟수가 byte 를 넘는다: " + maxTransfers);
    }

    /**
     * 비대칭 크기는 <b>단언하지 않고 관측값으로 남긴다.</b> ETL 회귀 감지용이다 (M3).
     * 값이 크게 변하면 시각표 데이터가 바뀌었다는 신호다.
     */
    @Test
    @DisplayName("[관측] 방향에 따른 소요시간 차이 분포")
    void observeAsymmetry() {
        load();
        int n = table.size();
        int[] diffs = new int[n * (n - 1) / 2];
        int k = 0, asymmetric = 0;
        for (int a = 0; a < n; a++) {
            for (int b = a + 1; b < n; b++) {
                int d = Math.abs(table.seconds(a, b) - table.seconds(b, a));
                diffs[k++] = d;
                if (d > 0) asymmetric++;
            }
        }
        java.util.Arrays.sort(diffs);
        System.out.printf("비대칭 쌍 %,d / %,d (%.1f%%)  |  중앙값 %d초  p95 %d초  최대 %d초%n",
                asymmetric, k, 100.0 * asymmetric / k,
                diffs[k / 2], diffs[(int) (k * 0.95)], diffs[k - 1]);
    }

    /**
     * <b>삼각부등식은 역 단위 표에서 성립하지 않을 수 있다.</b> 그래서 단언하지 않고 센다.
     *
     * 노드 단위라면 성립한다. 그런데 우리 표는 역 단위이고, 출발은 multi-source(모든 승강장에서
     * 거리 0)로 푼다. 그래서 {@code d(a,b) + d(b,c)} 에는 <b>b 에서 승강장을 갈아타는 비용이
     * 빠져 있다</b> — a→b 는 어느 승강장에 도착하고, b→c 는 다른 승강장에서 출발할 수 있다.
     * 실제로는 그 사이에 환승이 필요한데 합계에는 없다.
     *
     * 위반이 나오는 게 정상이고, <b>얼마나 나오는지</b>가 알고 싶은 값이다.
     */
    @Test
    @DisplayName("[관측] 삼각부등식 위반 — 역 단위 표에서는 성립하지 않는다")
    void observeTriangleInequality() {
        load();
        int n = table.size();
        Random random = new Random(42);   // 고정 시드 — 실행마다 같은 결과
        int samples = 200_000, violations = 0, worst = 0;
        String worstCase = "";

        for (int i = 0; i < samples; i++) {
            int a = random.nextInt(n), b = random.nextInt(n), c = random.nextInt(n);
            int direct = table.cost(a, c);
            int viaB = table.cost(a, b) + table.cost(b, c);
            if (direct > viaB) {
                violations++;
                if (direct - viaB > worst) {
                    worst = direct - viaB;
                    worstCase = "%s→%s 직접 %d초 > %s 경유 %d초".formatted(
                            table.stationNames().get(a), table.stationNames().get(c), direct,
                            table.stationNames().get(b), viaB);
                }
            }
        }
        System.out.printf("삼각부등식 위반 %,d / %,d (%.2f%%)  최대 격차 %d초%n",
                violations, samples, 100.0 * violations / samples, worst);
        if (!worstCase.isEmpty()) System.out.println("  최악 사례: " + worstCase);
    }

    /** 모든 간선의 방향을 뒤집은 그래프. 노드는 그대로다. */
    private static SubwayGraph transpose(SubwayGraph g) {
        SubwayGraph.Builder builder = SubwayGraph.builder();
        for (int i = 0; i < g.size(); i++) {
            builder.addNode(g.dbId(i), g.name(i), g.line(i));
        }
        for (int i = 0; i < g.size(); i++) {
            for (SubwayGraph.Edge e : g.edgesFrom(i)) {
                builder.addEdge(g.dbId(e.to()), g.dbId(i), e.seconds(), e.transfer());
            }
        }
        return builder.build();
    }
}
