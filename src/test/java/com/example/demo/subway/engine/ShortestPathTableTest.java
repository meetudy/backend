package com.example.demo.subway.engine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ShortestPathTable 스모크 테스트.
 *
 * 본격적인 정확성 검증(골든 케이스·삼각부등식·전치 일관성)은 M3 다.
 * 여기서 보는 건 셋뿐이다.
 *   1. 부팅 시 지을 만한 시간인가 (M1 체크리스트: "수 초 이내여야 정상")
 *   2. 역 단위로 접는 과정에서 값이 섞이지 않았나
 *   3. 표가 직접 돌린 다익스트라와 같은 답을 주나
 */
class ShortestPathTableTest {

    private static final CostModel MODEL = new CostModel(1.5, 120);

    @Test
    @DisplayName("801 노드 그래프에서 역 단위 APSP 를 짓는다")
    void buildsWithinSeconds() {
        SubwayGraph graph = SqlGraphLoader.load();
        StationIndex index = StationIndex.of(graph);

        long start = System.nanoTime();
        ShortestPathTable table = ShortestPathTable.build(graph, index, MODEL);
        long ms = (System.nanoTime() - start) / 1_000_000;

        System.out.printf("ShortestPathTable built in %dms — %d 역 × %d 역, 도달 불가 %d 쌍%n",
                ms, table.size(), table.size(), table.unreachablePairs());
        System.out.printf("  (그래프 %d 노드 / %d 간선, 모델 %s)%n",
                graph.size(), graph.edgeCount(), MODEL.label());

        assertEquals(index.size(), table.size());
        assertEquals(0, table.unreachablePairs(), "연결 컴포넌트가 1개이므로 도달 불가 쌍은 없어야 한다");
        assertTrue(ms < 30_000, "부팅 때 짓는 표다. 30초를 넘으면 설계를 다시 봐야 한다: " + ms + "ms");
    }

    @Test
    @DisplayName("자기 자신까지는 0초, 환승 0회")
    void selfDistanceIsZero() {
        ShortestPathTable table = table();
        for (int i = 0; i < table.size(); i++) {
            assertEquals(0, table.cost(i, i));
            assertEquals(0, table.seconds(i, i));
            assertEquals(0, table.transfers(i, i));
        }
    }

    @Test
    @DisplayName("네 층의 값이 같은 승강장에서 나온다 — 실존하지 않는 여정이 없다")
    void layersComeFromTheSamePlatform() {
        ShortestPathTable table = table();
        for (int a = 0; a < table.size(); a++) {
            for (int b = 0; b < table.size(); b++) {
                int seconds = table.seconds(a, b);
                int transferSeconds = table.transferSeconds(a, b);
                int transfers = table.transfers(a, b);

                // 환승 시간은 전체 소요 시간의 일부다. 다른 승강장 값이 섞이면 이게 깨진다.
                assertTrue(transferSeconds <= seconds,
                        "환승 시간이 전체보다 길다: " + name(table, a) + " → " + name(table, b)
                                + " (" + transferSeconds + " > " + seconds + ")");
                // 환승 횟수가 0이면 환승에 쓴 시간도 0이어야 한다. 역도 마찬가지.
                assertEquals(transfers == 0, transferSeconds == 0,
                        "환승 횟수와 환승 시간이 어긋난다: " + name(table, a) + " → " + name(table, b)
                                + " (" + transfers + "회, " + transferSeconds + "초)");
            }
        }
    }

    @Test
    @DisplayName("표가 직접 돌린 다익스트라와 같은 답을 준다")
    void agreesWithDirectDijkstra() {
        SubwayGraph graph = SqlGraphLoader.load();
        StationIndex index = StationIndex.of(graph);
        ShortestPathTable table = ShortestPathTable.build(graph, index, MODEL);

        List<String> samples = List.of("강남", "홍대입구", "노원", "사당", "상봉", "운정중앙", "동탄");
        for (String from : samples) {
            DijkstraSolver.Result direct = DijkstraSolver.solve(graph, index.nodesOf(from), MODEL);
            int a = table.indexOf(from);

            for (String to : samples) {
                // 표와 같은 방식으로 접는다 — cost 최소인 승강장을 고르고 그 값을 읽는다.
                int best = -1;
                for (int node : index.nodesOf(to)) {
                    if (best < 0 || direct.cost()[node] < direct.cost()[best]
                            || (direct.cost()[node] == direct.cost()[best]
                                && direct.transfers()[node] < direct.transfers()[best])) {
                        best = node;
                    }
                }
                int b = table.indexOf(to);
                assertEquals(direct.cost()[best], table.cost(a, b), from + " → " + to + " cost");
                assertEquals(direct.seconds()[best], table.seconds(a, b), from + " → " + to + " seconds");
                assertEquals(direct.transfers()[best], table.transfers(a, b), from + " → " + to + " transfers");
            }
        }

        // 눈으로도 한 번 보자. 실측 대조는 M3.
        int gangnam = table.indexOf("강남");
        int hongdae = table.indexOf("홍대입구");
        System.out.printf("홍대입구 → 강남 : 실제 %d초 (환승 %d회, 환승에 %d초) / 비용 %d%n",
                table.seconds(hongdae, gangnam), table.transfers(hongdae, gangnam),
                table.transferSeconds(hongdae, gangnam), table.cost(hongdae, gangnam));
    }

    private static ShortestPathTable table() {
        SubwayGraph graph = SqlGraphLoader.load();
        return ShortestPathTable.build(graph, StationIndex.of(graph), MODEL);
    }

    private static String name(ShortestPathTable table, int i) {
        return table.stationNames().get(i);
    }
}
