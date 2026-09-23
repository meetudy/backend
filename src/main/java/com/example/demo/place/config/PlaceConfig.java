package com.example.demo.place.config;

import com.example.demo.place.search.StationSearchCenter;
import com.example.demo.subway.engine.StationIndex;
import com.example.demo.subway.engine.SubwayGraph;
import com.example.demo.subway.entity.StationNode;
import com.example.demo.subway.repository.StationNodeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;
import java.util.stream.Collectors;

/** 장소 추천에 필요한 읽기 전용 객체를 부팅 시 만들어 Spring 빈으로 등록한다. */
@Configuration
public class PlaceConfig {

    private static final Logger log = LoggerFactory.getLogger(PlaceConfig.class);

    /**
     * 역별 검색·지도 중심점을 부팅 시 한 번 계산한다.
     *
     * <p>{@link StationSearchCenter} 자체에 {@code @Component}를 붙이지 않는 이유는 계산 클래스가
     * Spring과 JPA를 몰라야 작은 그래프만으로 단위 테스트할 수 있기 때문이다. DB 조회와 빈 등록만
     * 이 설정 클래스가 담당한다.</p>
     */
    @Bean
    public StationSearchCenter stationSearchCenter(StationNodeRepository nodeRepository,
                                                   SubwayGraph graph,
                                                   StationIndex stationIndex) {
        Map<Integer, StationSearchCenter.Coordinate> coordinates = nodeRepository.findAll().stream()
                .collect(Collectors.toUnmodifiableMap(
                        StationNode::getId,
                        node -> new StationSearchCenter.Coordinate(
                                node.getLatitude(), node.getLongitude())
                ));

        StationSearchCenter searchCenter = StationSearchCenter.build(graph, stationIndex, coordinates);
        log.info("StationSearchCenter built: {} stations", searchCenter.size());
        return searchCenter;
    }
}
