package com.example.demo.place.service;

/** 자체 장소·외부 검색이 공유하는 Haversine 직선거리. 도보 거리나 출입구 거리가 아니다. */
final class PlaceDistance {
    private PlaceDistance() {}

    static int meters(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.pow(Math.sin(dLat / 2), 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.pow(Math.sin(dLon / 2), 2);
        double meters = 6371000 * 2 * Math.asin(Math.sqrt(Math.min(1, Math.max(0, a))));
        // 800.1m가 800m 범위에 포함되지 않도록 기존 정책대로 올림한다.
        return (int) Math.ceil(meters);
    }
}
