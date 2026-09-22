package com.example.demo.place.search;

import com.example.demo.subway.engine.StationIndex;
import com.example.demo.subway.engine.SubwayGraph;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 역별 Kakao 검색 중심점과 지도 카메라 중심점을 부팅 시 한 번 계산해 보관한다.
 *
 * <p>이 좌표는 특정 출입구나 승강장의 실제 위치가 아니다. 같은 논리적 역에 속한 노드 좌표의
 * 평균이며 장소 검색 범위·UI 초기 화면 중심·도보 경로의 출발 기준점으로 사용한다. 카페 마커에는 각 장소의
 * 실제 좌표를 별도로 사용해야 한다.</p>
 *
 * <p>역을 이름으로 직접 묶지 않고 {@link StationIndex}가 정한 노드 묶음을 사용한다. 그래야 53km
 * 떨어진 두 양평역처럼 이름만 같은 역의 좌표가 하나로 평균 나는 오류를 막을 수 있다.</p>
 */
public final class StationSearchCenter {

    private static final int COORDINATE_SCALE = 7;

    private final Map<String, Coordinate> centers;

    private StationSearchCenter(Map<String, Coordinate> centers) {
        this.centers = Map.copyOf(centers);
    }

    public static StationSearchCenter build(SubwayGraph graph,
                                            StationIndex stationIndex,
                                            Map<Integer, Coordinate> coordinatesByNodeId) {
        Map<String, Coordinate> centers = new LinkedHashMap<>();

        for (String stationName : stationIndex.names()) {
            int[] nodeIndexes = stationIndex.nodesOf(stationName);
            BigDecimal latitudeSum = BigDecimal.ZERO;
            BigDecimal longitudeSum = BigDecimal.ZERO;

            for (int nodeIndex : nodeIndexes) {
                int nodeId = graph.dbId(nodeIndex);
                Coordinate coordinate = coordinatesByNodeId.get(nodeId);
                if (coordinate == null) {
                    throw new IllegalArgumentException("좌표가 없는 역 노드다: " + nodeId);
                }
                latitudeSum = latitudeSum.add(coordinate.latitude());
                longitudeSum = longitudeSum.add(coordinate.longitude());
            }

            BigDecimal count = BigDecimal.valueOf(nodeIndexes.length);
            centers.put(stationName, new Coordinate(
                    latitudeSum.divide(count, COORDINATE_SCALE, RoundingMode.HALF_UP),
                    longitudeSum.divide(count, COORDINATE_SCALE, RoundingMode.HALF_UP)
            ));
        }

        return new StationSearchCenter(centers);
    }

    public Coordinate get(String stationName) {
        Coordinate coordinate = centers.get(stationName);
        if (coordinate == null) {
            throw new IllegalArgumentException("검색 중심점이 없는 역이다: " + stationName);
        }
        return coordinate;
    }

    public int size() {
        return centers.size();
    }

    /** 위도·경도는 DB의 DECIMAL(10,7) 정밀도를 그대로 유지한다. */
    public record Coordinate(BigDecimal latitude, BigDecimal longitude) {
        public Coordinate {
            if (latitude == null || longitude == null) {
                throw new IllegalArgumentException("검색 중심점의 위도와 경도는 필수다");
            }
        }
    }
}
