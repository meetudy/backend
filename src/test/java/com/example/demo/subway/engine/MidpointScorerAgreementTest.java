package com.example.demo.subway.engine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 채점기의 두 경로가 같은 답을 내는지 대조한다.
 *
 * <pre>
 *   rank(SubwayGraph, StationIndex, ...)   실험 전용. 요청마다 다익스트라
 *   rank(ShortestPathTable, ...)           운영 경로. 표 조회만
 * </pre>
 *
 * 왜 둘이 있나 — §9-2/9-3 실험은 CostModel 을 5개 비교하는데, 모델이 바뀌면
 * 최단경로 자체가 달라져 표를 새로 지어야 한다(question.md Q11). 실험에서는 그때그때
 * 푸는 편이 간단하다. 운영은 모델이 하나로 고정이라 표가 훨씬 빠르다.
 *
 * <b>구현이 둘이면 언젠가 어긋난다.</b> 이 테스트가 그걸 잡는다.
 */
class MidpointScorerAgreementTest {

    private static final CostModel MODEL = new CostModel(1.5, 120);

    /** §9-2/9-3 표에 쓰인 케이스들. 실제 논의에 쓰인 조합이라 회귀 감지에 적합하다. */
    private static final List<List<String>> CASES = List.of(
            List.of("강남", "홍대입구", "건대입구"),                       // A 시내 3명
            List.of("수원", "의정부", "인천", "춘천"),                     // B 사방 4명
            List.of("노원", "사당", "명동"),                              // 4호선 3명
            List.of("대화", "오이도", "춘천", "동두천", "동탄"),            // 극단 5명
            List.of("신도림", "강남", "왕십리", "잠실")                    // 2호선 4명
    );

    @Test
    @DisplayName("그래프 경로와 표 경로가 같은 순위를 낸다")
    void bothPathsAgree() {
        SubwayGraph graph = SqlGraphLoader.load();
        StationIndex index = StationIndex.of(graph);
        ShortestPathTable table = ShortestPathTable.build(graph, index, MODEL);

        for (List<String> participants : CASES) {
            List<MidpointScorer.Candidate> viaGraph =
                    MidpointScorer.rank(graph, index, participants, MODEL);
            List<MidpointScorer.Candidate> viaTable =
                    MidpointScorer.rank(table, participants);

            assertEquals(viaGraph.size(), viaTable.size(), participants + " 후보 수");

            // 상위 10개만 본다. 하위권은 동점이 많아 이름순 정렬에 좌우되고, 실제로 쓰이지도 않는다.
            for (int i = 0; i < 10; i++) {
                MidpointScorer.Candidate g = viaGraph.get(i);
                MidpointScorer.Candidate t = viaTable.get(i);
                String where = participants + " " + (i + 1) + "위";
                assertEquals(g.station(), t.station(), where + " 역 이름");
                assertEquals(g.worstScore(), t.worstScore(), where + " 최악 점수");
                assertEquals(g.totalSeconds(), t.totalSeconds(), where + " 합계");
                assertEquals(g.worst().participant(), t.worst().participant(), where + " 최악 참가자");
                assertEquals(g.worst().seconds(), t.worst().seconds(), where + " 최악 소요초");
                assertEquals(g.worst().transfers(), t.worst().transfers(), where + " 최악 환승");
            }
        }
    }

    @Test
    @DisplayName("topDistinct 도 두 경로가 같은 역을 고른다")
    void topDistinctAgrees() {
        SubwayGraph graph = SqlGraphLoader.load();
        StationIndex index = StationIndex.of(graph);
        ShortestPathTable table = ShortestPathTable.build(graph, index, MODEL);
        int gap = 480;   // §9-4 잠정값 8분

        for (List<String> participants : CASES) {
            List<MidpointScorer.Candidate> rankedGraph =
                    MidpointScorer.rank(graph, index, participants, MODEL);
            List<MidpointScorer.Candidate> rankedTable =
                    MidpointScorer.rank(table, participants);

            List<String> viaGraph = MidpointScorer
                    .topDistinct(graph, index, rankedGraph, 3, gap)
                    .stream().map(MidpointScorer.Candidate::station).toList();
            List<String> viaTable = MidpointScorer
                    .topDistinct(table, rankedTable, 3, gap)
                    .stream().map(MidpointScorer.Candidate::station).toList();

            System.out.printf("%-40s → %s%n", participants, viaTable);
            assertEquals(viaGraph, viaTable, participants + " 후보 3개");
        }
    }
}
