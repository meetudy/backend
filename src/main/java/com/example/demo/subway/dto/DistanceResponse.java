package com.example.demo.subway.dto;

/**
 * 두 역 사이 최단경로 조회 결과.
 *
 * <b>{@code seconds} 와 {@code cost} 를 둘 다 내보내는 이유</b> —
 * {@code cost} 는 환승 페널티가 얹힌 값이라 <b>어느 경로를 고를지</b>를 정하는 데만 쓴다.
 * 사용자에게 "39분 30초"라고 보여줄 진짜 숫자는 {@code seconds} 다.
 * 둘을 섞으면 실제로 걸리지 않는 시간을 표시하게 된다.
 *
 * {@code duration} 은 그 seconds 를 사람이 읽는 형식으로 바꾼 것이다.
 * 카카오맵 실측과 눈으로 대조할 때 초 단위는 불편해서 넣었다 (M3).
 */
public record DistanceResponse(
        String from,
        String to,
        int seconds,
        String duration,
        int transfers,
        int transferSeconds,
        int cost
) {
    public static DistanceResponse of(String from, String to,
                                      int seconds, int transfers, int transferSeconds, int cost) {
        return new DistanceResponse(from, to, seconds, format(seconds), transfers, transferSeconds, cost);
    }

    private static String format(int seconds) {
        return seconds / 60 + "분 " + seconds % 60 + "초";
    }
}
