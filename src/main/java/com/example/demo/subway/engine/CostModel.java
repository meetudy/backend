package com.example.demo.subway.engine;

/**
 * 일반화 비용 모델 — "실제 시간"과 "체감 비용"을 분리한다.
 *
 * <pre>
 *   승차(RIDE) 비용     = 실제 초 × 1.0
 *   환승(TRANSFER) 비용 = 실제 초 × transferMultiplier + transferFixedSeconds
 * </pre>
 *
 * 왜 배수와 고정분을 둘 다 두나 (교통공학의 일반화 비용에서 쓰는 방식):
 * <ul>
 *   <li><b>배수</b> — 같은 1분이라도 앉아서 가는 것보다 계단 오르내리는 게 싫다.
 *       긴 환승을 자동으로 더 벌준다. 신촌(1214초)과 오이도(150초)를 구분해준다.</li>
 *   <li><b>고정분</b> — 아무리 짧아도 갈아타는 행위 자체에 부담이 있다.
 *       배수만 쓰면 공용 승강장 환승이 거의 공짜가 된다.</li>
 * </ul>
 *
 * 고정 페널티 방식도 이 틀로 표현된다 — {@code new CostModel(1.0, 420)}.
 * 그래서 두 방식을 같은 실험에서 나란히 비교할 수 있다.
 *
 * 순수 Java. Spring/JPA/Lombok import 금지 (CLAUDE.md §3-2).
 */
public record CostModel(double transferMultiplier, int transferFixedSeconds) {

    /** 페널티 없음. 실제 최단시간 그대로. */
    public static final CostModel PURE_TIME = new CostModel(1.0, 0);

    public CostModel {
        if (transferMultiplier < 1.0) {
            // 1.0 미만이면 환승을 실제 시간보다 싸게 치는 셈이라 의미가 없다.
            throw new IllegalArgumentException("배수는 1.0 이상이어야 한다: " + transferMultiplier);
        }
        if (transferFixedSeconds < 0) {
            throw new IllegalArgumentException("고정분은 음수일 수 없다: " + transferFixedSeconds);
        }
    }

    /** 예전 방식 — 환승 시간과 무관하게 일정액을 얹는다. */
    public static CostModel flat(int fixedSeconds) {
        return new CostModel(1.0, fixedSeconds);
    }

    public int edgeCost(int seconds, boolean transfer) {
        if (!transfer) return seconds;
        return (int) Math.round(seconds * transferMultiplier) + transferFixedSeconds;
    }

    /** 실제 시간 위에 얹히는 추가분. 모델 간 비교용. */
    public int surcharge(int transferSeconds) {
        return edgeCost(transferSeconds, true) - transferSeconds;
    }

    public String label() {
        return String.format("×%.1f+%d초", transferMultiplier, transferFixedSeconds);
    }
}
