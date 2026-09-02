package com.example.demo.place.search;

import com.example.demo.subway.engine.StationIndex;
import com.example.demo.subway.engine.SubwayGraph;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** 역 검색 중심점의 평균 계산과 동명이역 분리를 순수 Java로 검증한다. */
class StationSearchCenterTest {

    @Test
    @DisplayName("환승으로 연결된 같은 역의 노드 좌표를 평균한다")
    void averagesNodesOfOneLogicalStation() {
        SubwayGraph graph = sampleGraph();
        StationSearchCenter centers = StationSearchCenter.build(
                graph,
                StationIndex.of(graph),
                sampleCoordinates()
        );

        assertEquals(new BigDecimal("37.5000000"), centers.get("강남").latitude());
        assertEquals(new BigDecimal("127.0300000"), centers.get("강남").longitude());
    }

    @Test
    @DisplayName("이름만 같고 환승으로 연결되지 않은 역은 서로 평균하지 않는다")
    void keepsSameNameStationsSeparate() {
        SubwayGraph graph = sampleGraph();
        StationSearchCenter centers = StationSearchCenter.build(
                graph,
                StationIndex.of(graph),
                sampleCoordinates()
        );

        assertEquals(new BigDecimal("37.5200000"), centers.get("양평(5호선)").latitude());
        assertEquals(new BigDecimal("37.4900000"), centers.get("양평(경의·중앙선)").latitude());
        assertThrows(IllegalArgumentException.class, () -> centers.get("양평"));
    }

    @Test
    @DisplayName("한 노드라도 좌표가 없으면 잘못된 중심점을 만들지 않고 즉시 실패한다")
    void rejectsMissingNodeCoordinate() {
        SubwayGraph graph = sampleGraph();
        Map<Integer, StationSearchCenter.Coordinate> missing = Map.of(
                1, coordinate("37.4900000", "127.0200000")
        );

        assertThrows(IllegalArgumentException.class,
                () -> StationSearchCenter.build(graph, StationIndex.of(graph), missing));
    }

    private SubwayGraph sampleGraph() {
        return SubwayGraph.builder()
                .addNode(1, "강남", "2")
                .addNode(2, "강남", "신분당선")
                .addNode(3, "양평", "5")
                .addNode(4, "양평", "경의·중앙선")
                .addEdge(1, 2, 300, true)
                .addEdge(2, 1, 300, true)
                .build();
    }

    private Map<Integer, StationSearchCenter.Coordinate> sampleCoordinates() {
        return Map.of(
                1, coordinate("37.4900000", "127.0200000"),
                2, coordinate("37.5100000", "127.0400000"),
                3, coordinate("37.5200000", "126.8900000"),
                4, coordinate("37.4900000", "127.4900000")
        );
    }

    private StationSearchCenter.Coordinate coordinate(String latitude, String longitude) {
        return new StationSearchCenter.Coordinate(
                new BigDecimal(latitude), new BigDecimal(longitude));
    }
}
