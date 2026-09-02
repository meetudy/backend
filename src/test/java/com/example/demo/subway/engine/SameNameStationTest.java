package com.example.demo.subway.engine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 동명이역 회귀 테스트.
 *
 * 양평(5호선, 영등포)과 양평(경의·중앙선, 경기 양평군)은 53km 떨어져 있다.
 * 이름으로 묶으면 순간이동이 생기고, 중간지점 추천이 통째로 틀린다.
 */
class SameNameStationTest {

    private static final CostModel MODEL = new CostModel(1.5, 120);

    @Test
    @DisplayName("양평은 두 역으로 갈라지고, 나머지는 이름 그대로다")
    void yangpyeongIsSplit() {
        StationIndex index = StationIndex.of(SqlGraphLoader.load());

        assertFalse(index.contains("양평"), "'양평' 단독 이름은 없어야 한다 — 어느 쪽인지 알 수 없다");
        assertTrue(index.contains("양평(5호선)"));
        assertTrue(index.contains("양평(경의·중앙선)"));

        // 갈라진 건 양평 하나뿐. 나머지 환승역은 그대로 한 역이다.
        assertTrue(index.contains("상봉"), "3중 환승역은 환승으로 이어져 있으므로 한 역");
        assertTrue(index.contains("강남"));
        assertEquals(659, index.size(), "658 + 양평 분리 1");

        long suffixed = index.names().stream().filter(n -> n.contains("(")).count();
        assertEquals(2, suffixed, "노선이 덧붙은 역은 양평 둘뿐");
    }

    @Test
    @DisplayName("순간이동이 사라진다 — 아신↔우장산 사이에 양평 지름길이 없다")
    void noTeleportShortcut() {
        SubwayGraph graph = SqlGraphLoader.load();
        StationIndex index = StationIndex.of(graph);
        ShortestPathTable table = ShortestPathTable.build(graph, index, MODEL);

        int asin = table.indexOf("아신");
        int ujangsan = table.indexOf("우장산");
        int east = table.indexOf("양평(경의·중앙선)");
        int west = table.indexOf("양평(5호선)");

        // 두 양평 사이는 실제로 아주 멀다. 예전에는 이 구간이 0 초짜리 순간이동이었다.
        int between = Math.min(table.seconds(east, west), table.seconds(west, east));
        assertTrue(between > 3600, "두 양평 사이가 1시간 이상이어야 한다: " + between + "초");

        // 경유가 직접보다 빠를 수 없다 — 각 양평에 대해 삼각부등식이 살아난다.
        for (int via : new int[]{east, west}) {
            assertTrue(table.cost(asin, ujangsan) <= table.cost(asin, via) + table.cost(via, ujangsan),
                    "양평 경유가 직접보다 싸면 안 된다");
        }
    }

    @Test
    @DisplayName("중간지점이 더 이상 양평을 고르지 않는다")
    void midpointNoLongerPicksYangpyeong() {
        SubwayGraph graph = SqlGraphLoader.load();
        StationIndex index = StationIndex.of(graph);
        ShortestPathTable table = ShortestPathTable.build(graph, index, MODEL);

        List<String> participants = List.of("아신", "우장산");
        List<MidpointScorer.Candidate> ranked = MidpointScorer.rank(table, participants);
        MidpointScorer.Candidate top = ranked.get(0);

        System.out.printf("%s → 1위 %s (최악 %d분 %d초)%n", participants, top.station(),
                top.worst().seconds() / 60, top.worst().seconds() % 60);

        assertFalse(top.station().startsWith("양평"),
                "양평이 1위면 두 사람이 53km 떨어진 곳에서 기다리게 된다");
        // 예전에는 "11분" 이라는 가짜 답이 나왔다. 진짜 답은 40분을 넘는다.
        assertTrue(top.worst().seconds() > 2400,
                "최악이 40분 미만이면 또 순간이동을 탄 것이다: " + top.worst().seconds() + "초");
    }
}
