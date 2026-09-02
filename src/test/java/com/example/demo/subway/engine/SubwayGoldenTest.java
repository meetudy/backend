package com.example.demo.subway.engine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 골든 테스트 — 엔진 값을 <b>외부 기준</b>과 대조한다.
 *
 * <h3>왜 필요한가 (→ question.md Q19)</h3>
 * 속성 테스트·Agreement·§9-6 실험은 전부 <b>내부 일관성</b>이다. 자기 자신과 비교하므로
 * <b>스케일 오류를 원리적으로 못 잡는다.</b> ETL 이 모든 간선을 20% 짧게 만들어도 전부 통과한다.
 * 순위를 보존하는 오류(스케일·오프셋·단위)는 상대 비교로 절대 드러나지 않는다.
 *
 * <h3>"실측"이 아니라 "기준값"이다</h3>
 * 카카오맵이 주는 값도 실제로 잰 게 아니라 계산한 값이다. 우리가 하는 것은 <b>제3자와의 대조</b>이고,
 * 차이가 크다고 해서 우리가 틀렸다는 뜻은 아니다. 특히 GTX-A 는 우리가 수동 수집한 구간이다.
 *
 * <h3>모델은 PURE_TIME 이다</h3>
 * 검증 대상은 <b>ETL 이 만든 간선 초 수</b>이지 채점 모델이 아니다. 환승 페널티는 경로 선택을
 * 바꾸므로(Q11) 여기서는 잡음이다. 기준값도 "최소 시간" 기준이라 축이 맞는다.
 *
 * <h3>왜 ±3분으로 단언하지 않는가 — 편향이 있고, 원인을 안다</h3>
 * 우리 값은 <b>열차를 새로 타는 횟수 1회당 2~3.5분 짧다</b>(배차 대기 누락, → Q20, M4).
 * ±3분 고정으로 판정하면 수원→의정부(-210초)가 실패하는데, 그것은 <b>지금 고칠 것이 아니라
 * M4 에서 고치기로 한 것</b>이다. 지금 부러뜨려두면 테스트가 "고쳐야 할 것"을 계속 빨간불로 띄운다.
 *
 * 그래서 <b>차이의 방향과 상한</b>을 단언한다.
 * <ul>
 *   <li>우리 값이 기준값보다 <b>길면</b> 안 된다 — 대기 누락은 짧아지는 방향으로만 작동한다</li>
 *   <li>부족분이 <b>갈아탐 1회당 5분</b>을 넘으면 안 된다 — 배차 대기로 설명 가능한 범위</li>
 * </ul>
 * M4 에서 대기를 넣으면 차이가 <b>줄고</b>, 이 테스트는 그대로 통과한다.
 * ETL 이 망가져 값이 튀면 잡힌다. 즉 <b>회귀 감지는 유지하면서 알려진 편차를 허용</b>한다.
 *
 * 순수 JUnit. Spring 도 DB 도 쓰지 않는다 (CLAUDE.md M3 — Testcontainers 폐기).
 */
class SubwayGoldenTest {

    /**
     * @param boardings 열차를 새로 타는 횟수. <b>환승 횟수와 다르다.</b>
     *                  수원→의정부는 TRANSFER 간선을 안 지나지만(환승 0) 1호선 운행 계통이
     *                  갈려 실제로는 한 번 갈아탄다. 우리 그래프에 없는 개념이라 손으로 적는다.
     */
    private record Golden(String from, String to, int referenceSeconds, int boardings, String note) {}

    /** 기준값 출처: 카카오맵, 2026-08-24 수집, 최소 환승 기준. */
    private static final Golden[] REFERENCED = {
            new Golden("수원", "의정부", 118 * 60, 1, "1호선. 계통이 갈려 중간에 갈아탄다"),
            new Golden("강남", "상봉", 34 * 60, 1, "신분당선→7호선 34분 / 2호선→7호선 38분"),
            new Golden("대곡", "연신내", 6 * 60, 0, "GTX-A 1정거장. 갈아탐 0회 — 편차가 없어야 한다"),
    };

    /** 갈아탐 1회당 허용 부족분. 배차 대기(간격÷2)로 설명 가능한 상한. */
    private static final int SHORTFALL_PER_BOARDING = 300;

    /** 기준값이 우리보다 짧게 나올 여지. 반올림·측정 시점 차이 흡수. */
    private static final int OVERSHOOT_TOLERANCE = 60;

    /**
     * 회귀 스냅샷 — 기준값이 없는 케이스. "오늘의 답"을 박아두고 코드 변경으로 바뀌면 알린다.
     * 정답이 아니다. §9-3 이 확정되고 기준값이 모이면 정답으로 승격한다.
     */
    private record Snapshot(String from, String to, int seconds, int transfers, String why) {}

    private static final Snapshot[] SNAPSHOTS = {
            new Snapshot("수원", "의정부", 6870, 0, "스케일 — 가장 길고 환승 잡음 0"),
            new Snapshot("강남", "잠실", 720, 0, "짧은 쪽 대조군"),
            new Snapshot("강남", "상봉", 1907, 1, "환승 1회"),
            new Snapshot("강남", "의정부", 3964, 2, "환승 2회"),
            new Snapshot("대곡", "연신내", 365, 0, "GTX-A — 수동 수집 구간"),
            new Snapshot("운정중앙", "동탄", 6563, 4, "두 CostModel 이 갈리는 유일한 쌍 (×1.5+120 은 6819초/환승3)"),
            new Snapshot("성수", "신설동", 540, 0, "2호선 지선"),
            new Snapshot("발곡", "탑석", 1201, 0, "의정부경전철 — line_no 가 '의정부'인 특이 데이터"),
            new Snapshot("아신", "우장산", 6259, 1, "Q18 회귀 — 동명이역(양평)을 한 역으로 묶으면 1051초로 무너진다"),
    };

    private static ShortestPathTable table;

    private static ShortestPathTable table() {
        if (table == null) {
            SubwayGraph graph = SqlGraphLoader.load();
            table = ShortestPathTable.build(graph, StationIndex.of(graph), CostModel.PURE_TIME);
        }
        return table;
    }

    @Test
    @DisplayName("기준값 대조 — 우리가 더 길면 안 되고, 부족분은 갈아탐으로 설명돼야 한다")
    void compareWithReference() {
        ShortestPathTable t = table();

        // 단언보다 출력이 먼저다. 첫 케이스에서 터지면 나머지를 못 본다.
        // 전부 본 뒤에 판정해야 "전부 우리가 짧다"는 편향이 보인다 — 그게 이 테스트의 수확이다.
        System.out.printf("%-9s %-9s %10s %10s %10s %8s%n",
                "출발", "도착", "우리", "기준", "차이", "갈아탐");
        System.out.println("-".repeat(62));

        List<Executable> checks = new ArrayList<>();
        long shortfallSum = 0;
        int boardingSum = 0;

        for (Golden g : REFERENCED) {
            int ours = t.seconds(t.indexOf(g.from()), t.indexOf(g.to()));
            int diff = ours - g.referenceSeconds();
            System.out.printf("%-9s %-9s %10s %10s %10s %8d   %s%n",
                    g.from(), g.to(), mmss(ours), mmss(g.referenceSeconds()), signed(diff),
                    g.boardings(), g.note());

            if (diff < 0) {
                shortfallSum += -diff;
                boardingSum += g.boardings();
            }
            int allowed = g.boardings() * SHORTFALL_PER_BOARDING + OVERSHOOT_TOLERANCE;
            checks.add(() -> assertTrue(diff <= OVERSHOOT_TOLERANCE,
                    () -> g.from() + "→" + g.to() + " 우리 값이 기준보다 길다: " + signed(diff)
                          + " — 대기 누락은 짧아지는 방향으로만 작동한다. 다른 원인이다"));
            checks.add(() -> assertTrue(-diff <= allowed,
                    () -> g.from() + "→" + g.to() + " 부족분 " + (-diff) + "초가 갈아탐 "
                          + g.boardings() + "회로 설명되지 않는다 (상한 " + allowed + "초)"));
        }

        System.out.println();
        if (boardingSum > 0) {
            System.out.printf("관측 — 갈아탐 1회당 평균 부족분: %s  (M4 에서 이 값이 줄어야 한다)%n",
                    mmss((int) (shortfallSum / boardingSum)));
        }

        assertAll(checks.stream());
    }

    @Test
    @DisplayName("회귀 스냅샷 — 오늘의 답이 바뀌면 알린다 (정답이 아니다)")
    void regressionSnapshots() {
        ShortestPathTable t = table();
        assertAll(java.util.Arrays.stream(SNAPSHOTS).map(s -> () -> {
            int from = t.indexOf(s.from());
            int to = t.indexOf(s.to());
            assertEquals(s.seconds(), t.seconds(from, to),
                    s.from() + "→" + s.to() + " 소요초 (" + s.why() + ")");
            assertEquals(s.transfers(), t.transfers(from, to),
                    s.from() + "→" + s.to() + " 환승 횟수 (" + s.why() + ")");
        }));
    }

    private static String mmss(int seconds) {
        return String.format("%d분%02d초", seconds / 60, seconds % 60);
    }

    private static String signed(int seconds) {
        return (seconds < 0 ? "-" : "+") + mmss(Math.abs(seconds));
    }
}
