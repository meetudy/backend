package com.example.demo.subway.config;

import com.example.demo.subway.engine.CostModel;
import com.example.demo.subway.engine.ShortestPathTable;
import com.example.demo.subway.engine.StationIndex;
import com.example.demo.subway.engine.SubwayGraph;
import com.example.demo.subway.entity.StationEdge;
import com.example.demo.subway.entity.StationNode;
import com.example.demo.subway.repository.StationEdgeRepository;
import com.example.demo.subway.repository.StationNodeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * 부팅 시 DB → 그래프 → APSP 표를 만들어 빈으로 올린다. <b>런타임 조회는 여기서 끝난다.</b>
 *
 * <pre>
 *   station_nodes / station_edges  ──findAll()──▶  SubwayGraph
 *                                                      ├──▶ StationIndex
 *                                                      └──▶ ShortestPathTable (APSP)
 * </pre>
 *
 * <h3>왜 엔진 클래스에 @Component 를 안 붙이고 여기서 @Bean 으로 만드나</h3>
 * {@code subway.engine} 은 Spring 을 몰라야 한다 (CLAUDE.md §3-2).
 * 어노테이션을 붙이면 그 클래스가 프레임워크에 묶여서, 테스트에서 6개짜리 장난감 그래프로
 * 갈아끼우거나 채점 기준을 여러 개 나란히 돌리는 게 어려워진다.
 * <b>@Bean 메서드로 등록하면 클래스는 프레임워크를 모른 채 빈이 된다.</b> DI 를 포기하는 게 아니다.
 *
 * <h3>빈 사이 의존을 메서드 파라미터로 표현한다</h3>
 * {@code shortestPathTable(SubwayGraph, ...)} 처럼 인자로 받으면 스프링이 순서를 알아서 잡는다.
 * 필드에 담아두고 돌려쓰지 않는 이유는, 이 방식이 <b>무엇이 무엇에 의존하는지를 시그니처에</b>
 * 드러내기 때문이다.
 *
 * <h3>왜 @Bean 안에서 즉시 짓나 (지연 로딩이 아니라)</h3>
 * 빈이 만들어졌다 = 표가 다 지어졌다. 이후 누가 주입받든 <b>항상 준비된 상태</b>라
 * "아직 안 됐음" 상태를 관리할 필요가 없다.
 * 실패하면 부팅이 실패한다 — 경로를 못 찾는 앱이 살아서 200 을 뱉는 것보다 낫다.
 */
@Configuration
public class SubwayGraphConfig {

    private static final Logger log = LoggerFactory.getLogger(SubwayGraphConfig.class);

    /** ETL 의 edge_type 값. 이 문자열이면 환승 간선이다. */
    private static final String TRANSFER = "TRANSFER";

    /**
     * 환승 비용 모델.
     *
     * <b>값을 코드에 박지 않고 yml 에서 읽는다.</b> ×1.5+120 은 §9-2 실험에서 유력하다고
     * 나왔을 뿐 <b>팀 확정 전</b>이고, §9-3(minimax 가 환승을 남에게 떠넘기는 문제) 결론에 따라
     * 바뀔 수 있다. 프로파일마다 다른 값으로 띄워 비교하는 것도 이래야 가능하다.
     *
     * 이 값이 바뀌면 {@link ShortestPathTable} 을 새로 지어야 한다 —
     * 환승 페널티는 채점이 아니라 <b>경로 선택</b>을 바꾸기 때문이다 (question.md Q11).
     * 빈 의존 관계가 그걸 그대로 표현한다: costModel 이 바뀌면 표도 다시 만들어진다.
     */
    @Bean
    public CostModel costModel(
            @Value("${subway.transfer.multiplier:1.5}") double multiplier,
            @Value("${subway.transfer.fixed-seconds:120}") int fixedSeconds) {
        CostModel model = new CostModel(multiplier, fixedSeconds);
        log.info("CostModel: {} (§9-2 팀 확정 전 잠정값)", model.label());
        return model;
    }

    /**
     * DB 를 읽어 그래프를 만든다. <b>edge 테이블을 조회하는 코드는 여기가 유일하다</b> (§3-1).
     *
     * is_supported 로 거르지 않는다 — 현재 전부 true 이고, 테스트용 SqlGraphLoader 도
     * 거르지 않는다. 두 경로가 같은 그래프를 만들어야 서로 대조할 수 있다.
     */
    @Bean
    public SubwayGraph subwayGraph(StationNodeRepository nodeRepository,
                                   StationEdgeRepository edgeRepository) {
        List<StationNode> nodes = nodeRepository.findAll();
        List<StationEdge> edges = edgeRepository.findAll();

        SubwayGraph.Builder builder = SubwayGraph.builder();
        for (StationNode node : nodes) {
            // 여기서 중복 nodeKey 가 있으면 예외가 나고 부팅이 멈춘다.
            // ETL 이 환승 표현을 바꾸면 제일 먼저 터질 자리다 (§6 M1).
            builder.addNode(node.getId(), node.getStationName(), node.getLineNo());
        }
        for (StationEdge edge : edges) {
            builder.addEdge(edge.getFromNodeId(), edge.getToNodeId(), edge.getSeconds(),
                    TRANSFER.equals(edge.getEdgeType()));
        }
        SubwayGraph graph = builder.build();

        log.info("SubwayGraph built: {} nodes, {} edges", graph.size(), graph.edgeCount());
        return graph;
    }

    /** 역명 → 그 역의 승강장 노드들. 채점이 역 단위이기 때문에 필요하다 (§3-6). */
    @Bean
    public StationIndex stationIndex(SubwayGraph graph) {
        StationIndex index = StationIndex.of(graph);
        log.info("StationIndex built: {} stations (from {} nodes)", index.size(), graph.size());
        return index;
    }

    /**
     * 전 역 쌍 최단경로 표. <b>부팅 시 한 번만</b> 짓는다 (§3-3).
     * 요청마다 다익스트라를 돌리는 것은 금지다 (§5) — 그 대안이 이 표다.
     */
    @Bean
    public ShortestPathTable shortestPathTable(SubwayGraph graph, StationIndex index, CostModel model) {
        long start = System.nanoTime();
        ShortestPathTable table = ShortestPathTable.build(graph, index, model);
        long ms = (System.nanoTime() - start) / 1_000_000;

        log.info("ShortestPathTable built in {}ms — {} x {} stations, unreachable pairs: {}",
                ms, table.size(), table.size(), table.unreachablePairs());
        if (table.unreachablePairs() > 0) {
            // 연결 컴포넌트가 1개라고 확인해둔 데이터다. 0 이 아니면 ETL 이 바뀐 것이다.
            log.warn("도달 불가 쌍이 {} 개다. 연결 컴포넌트가 1개가 아니다 — ETL 을 의심할 것.",
                    table.unreachablePairs());
        }
        return table;
    }
}
