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
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import com.example.demo.place.service.CuratedPlaceStationService;

import java.util.Map;
import java.util.stream.Collectors;

/** 장소 추천에 필요한 읽기 전용 객체를 부팅 시 만들어 Spring 빈으로 등록한다. */
@Configuration
public class PlaceConfig {

    private static final Logger log = LoggerFactory.getLogger(PlaceConfig.class);

    /** 평상시 부팅에는 DB를 변경하지 않는다. 초기 적재/명시적 재구축 때만 옵션으로 실행한다. */
    @Bean
    @ConditionalOnProperty(name = "app.place.rebuild-station-links", havingValue = "true")
    public ApplicationRunner rebuildPlaceStationLinks(CuratedPlaceStationService service, StationIndex index) {
        return args -> {
            int stored = service.rebuildAll();
            int queried = 0;
            for (String station : index.names()) {
                var results = service.findNearby(station);
                if (!results.isEmpty()) log.info("Curated nearby {}: {}", station, results.size());
                queried += results.size();
            }
            if (stored != queried) throw new com.example.demo.common.exception.BusinessException(
                    com.example.demo.common.exception.ErrorCode.INTERNAL_ERROR, "역 연결 저장/조회 수 불일치");
            log.info("Curated station links rebuilt and queried: {}", stored);
        };
    }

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
