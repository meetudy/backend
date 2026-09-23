package com.example.demo.place.repository;

import com.example.demo.place.collector.KakaoPlaceCollector;
import com.example.demo.place.controller.PlaceController;
import com.example.demo.place.entity.*;
import com.example.demo.place.search.StationSearchCenter;
import com.example.demo.place.service.CuratedPlaceNearbyService;
import com.example.demo.place.service.PlaceService;
import com.example.demo.subway.engine.StationIndex;
import com.example.demo.subway.engine.SubwayGraph;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

/** V22→V23 보존/중단, 전체 엔티티 validate, 실제 JPA 주변 조회와 HTTP 계약을 격리 DB에서 검증한다. */
@Tag("external")
class SchemaSimplificationMysqlIntegrationTest {
    private static final String BASE = "jdbc:mysql://127.0.0.1:3311/";
    private static final String OPTIONS = "?allowPublicKeyRetrieval=true&useSSL=false";
    private static final List<String> REMOVED = List.of("place","station_collection","facility_report","curated_place_station");
    private String schema;
    private JdbcTemplate admin;
    private JdbcTemplate jdbc;
    private DriverManagerDataSource source;
    private LocalContainerEntityManagerFactoryBean factory;
    private AnnotationConfigApplicationContext context;

    @BeforeEach void createOwnSchemaAtV22() {
        schema = "schema_v23_verify_" + Long.toUnsignedString(System.nanoTime());
        admin = new JdbcTemplate(new DriverManagerDataSource(BASE + OPTIONS,"root",""));
        admin.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
        source = new DriverManagerDataSource(BASE + schema + OPTIONS,"root","");
        jdbc = new JdbcTemplate(source);
        Flyway.configure().dataSource(source).target("22").cleanDisabled(true).load().migrate();
    }

    @AfterEach void removeOnlyOwnSchema() {
        if (context != null) context.close();
        if (factory != null) factory.destroy();
        // 고정 검증 포트에서 이 테스트가 만든 고유 스키마만 정리한다.
        if (admin != null && schema != null) admin.execute("DROP DATABASE " + schema);
    }

    @ParameterizedTest
    @ValueSource(strings={"place","station_collection","facility_report"})
    void stopsBeforeAnyDropWhenLegacyDataExists(String table) {
        if (table.equals("place") || table.equals("station_collection")) {
            jdbc.update("INSERT INTO station_collection VALUES('보존',NOW(),0)");
        }
        if (table.equals("place")) jdbc.update("""
                INSERT INTO place(station_name,kakao_id,name,fetched_at)
                VALUES('보존','987654321','legacy evidence',NOW())
                """);
        if (table.equals("facility_report")) jdbc.update("""
                INSERT INTO facility_report(curated_place_id,submitter_type,power_level,created_at)
                VALUES(1,'ANONYMOUS','FEW',NOW())
                """);
        var before = snapshot(tables());
        assertThatThrownBy(this::migrate).hasStackTraceContaining("v23_require_empty_legacy_tables");
        assertThat(tables()).containsAll(REMOVED).hasSize(17);
        assertThat(snapshot(tables())).isEqualTo(before);
    }

    @Test void preservesEveryRemainingTableAndMatches86StoredLinks() throws Exception {
        seedRetainedData();
        var expected = legacyLinks();
        for (var link : expected) jdbc.update("""
                INSERT INTO curated_place_station(curated_place_id,station_name,straight_line_distance_meters)
                VALUES(?,?,?)
                """,link.placeId(),link.station(),link.distance());
        var retained = tables().stream().filter(t -> !REMOVED.contains(t)).toList();
        var before = snapshot(retained);
        migrate();
        assertThat(tables()).hasSize(13).doesNotContainAnyElementsOf(REMOVED);
        assertThat(snapshot(retained)).isEqualTo(before);
        var nearby = startJpa();
        var index = context.getBean(StationIndex.class);
        Set<Link> calculated = new HashSet<>();
        for (var station : index.names()) {
            for (var p : nearby.findNearby(station)) {
                calculated.add(new Link(p.place().getId(),station,p.distanceMeters()));
                // 서비스 트랜잭션이 닫힌 뒤에도 ID·기본정보가 준비되어 있어야 한다.
                assertThat(p.place().getPlaceIdentity().getId()).isNotNull();
                p.place().getKakaoPlaceId();
            }
        }
        assertThat(calculated).hasSize(86).containsExactlyInAnyOrderElementsOf(expected);
    }

    @Test void readsLatestCoordinatesAndVisibilityWithoutRebuildAndKeepsHttpIds() throws Exception {
        migrate();
        var nearby = startJpa();
        var centers = context.getBean(StationSearchCenter.class);
        var center = centers.get("왕십리");
        // 의도적으로 자체 PK와 공통 ID를 다르게 만든다.
        jdbc.update("INSERT INTO place_identity(id,kakao_place_id) VALUES(910001,'991001')");
        jdbc.update("""
                INSERT INTO curated_place(id,place_identity_id,name,place_type,visibility_status,
                    latitude,longitude,basic_source_type,basic_checked_at,created_at,updated_at)
                VALUES(920001,910001,'검증 카페','CAFE','ACTIVE',?,?,'DIRECT',NOW(),NOW(),NOW())
                """,center.latitude(),center.longitude());
        assertThat(nearby.findNearby("왕십리")).anyMatch(p -> p.place().getId()==920001L && p.distanceMeters()==0);

        var stats=factory.getObject().unwrap(org.hibernate.SessionFactory.class).getStatistics();
        stats.clear();
        var results=nearby.findNearby("왕십리");
        results.forEach(p -> { p.place().getName(); p.place().getKakaoPlaceId(); p.place().getPlaceIdentity().getId(); });
        assertThat(stats.getPrepareStatementCount()).isEqualTo(1);

        var collector=mock(KakaoPlaceCollector.class);
        when(collector.collectByDistance(any())).thenReturn(List.of());
        var api=new PlaceController(new PlaceService(nearby,collector,centers,new RatingPlaceRepository(jdbc)));
        standaloneSetup(api).build().perform(get("/api/stations/왕십리/places"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.station").value("왕십리"))
                .andExpect(jsonPath("$.data.radiusMeters").value(800))
                .andExpect(jsonPath("$.data.places[?(@.sourceId == '920001')].placeId").value(org.hamcrest.Matchers.contains(910001)))
                .andExpect(jsonPath("$.data.places[?(@.sourceId == '920001')].straightLineDistanceMeters").value(org.hamcrest.Matchers.contains(0)));

        jdbc.update("UPDATE curated_place SET visibility_status='HIDDEN' WHERE id=920001");
        assertMissing(nearby);
        jdbc.update("UPDATE curated_place SET visibility_status='REVIEW_REQUIRED' WHERE id=920001");
        assertMissing(nearby);
        jdbc.update("UPDATE curated_place SET visibility_status='ACTIVE',latitude=NULL,longitude=NULL WHERE id=920001");
        assertMissing(nearby);
        jdbc.update("UPDATE curated_place SET latitude=0,longitude=0 WHERE id=920001");
        assertMissing(nearby);
        jdbc.update("UPDATE curated_place SET latitude=?,longitude=? WHERE id=920001",center.latitude(),center.longitude());
        assertThat(nearby.findNearby("왕십리")).anyMatch(p -> p.place().getId()==920001L);
    }

    private void assertMissing(CuratedPlaceNearbyService nearby) {
        assertThat(nearby.findNearby("왕십리")).noneMatch(p -> p.place().getId()==920001L);
    }

    private void migrate() {
        Flyway.configure().dataSource(source).target("23").cleanDisabled(true).load().migrate();
    }

    private List<String> tables() {
        return jdbc.queryForList("SELECT table_name FROM information_schema.tables WHERE table_schema=? AND table_name<>'flyway_schema_history' ORDER BY table_name",String.class,schema);
    }

    private Map<String,List<Map<String,Object>>> snapshot(List<String> names) {
        Map<String,List<Map<String,Object>>> result=new LinkedHashMap<>();
        for (var table : names) {
            var rows=jdbc.queryForList("SELECT * FROM " + table + " ORDER BY 1");
            // JDBC는 BLOB을 새 byte[]로 반환하므로 내용을 비교할 수 있게 정규화한다.
            rows.forEach(row -> row.replaceAll((key,value) -> value instanceof byte[] bytes ? HexFormat.of().formatHex(bytes) : value));
            result.put(table,rows);
        }
        return result;
    }

    private void seedRetainedData() {
        jdbc.update("""
                INSERT INTO room(id,code,title,host_token,status,created_at,expires_at,expected_participant_count)
                VALUES(900001,'V23TEST','보존 모임','12345678-1234-1234-1234-123456789012','OPEN',NOW(),DATE_ADD(NOW(),INTERVAL 1 DAY),3)
                """);
        jdbc.update("INSERT INTO participant(room_id,nickname,station_name,created_at) VALUES(900001,'참가자','왕십리',NOW())");
        jdbc.update("INSERT INTO submission_notification_activation VALUES(1,'2030-01-01 00:00:00.123456')");
        jdbc.update("""
                INSERT INTO submission_notification_job(id,window_start,window_end,status,attempt_count)
                VALUES(900001,'2030-01-01 20:00:00','2030-01-02 20:00:00','SUCCEEDED',1)
                """);
        jdbc.update("UPDATE place_submission SET notification_job_id=900001 WHERE id=1");
        jdbc.update("INSERT INTO place_submission_photo(submission_id,display_order,image_data) VALUES(1,1,X'FFD8FFD9')");
        jdbc.update("INSERT INTO place_submission_lookup(submission_id,lookup_status,created_at,updated_at) VALUES(1,'NEEDS_REVIEW',NOW(),NOW())");
        jdbc.update("INSERT INTO place_rating(place_identity_id,anonymous_identifier,score) VALUES(1,'12345678-1234-4234-8234-123456789012',4)");
    }

    private CuratedPlaceNearbyService startJpa() {
        factory=new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(source);
        factory.setPackagesToScan("com.example.demo");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto","validate",
                "hibernate.physical_naming_strategy","org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl",
                "hibernate.generate_statistics","true"));
        factory.afterPropertiesSet();
        var manager=new JpaTransactionManager(factory.getObject());
        manager.afterPropertiesSet();
        var repositories=new JpaRepositoryFactory(SharedEntityManagerCreator.createSharedEntityManager(factory.getObject()));
        var graphBuilder=SubwayGraph.builder();
        jdbc.query("SELECT id,station_name,line_no FROM station_nodes",rs -> {
            graphBuilder.addNode(rs.getInt(1),rs.getString(2),rs.getString(3));
        });
        jdbc.query("SELECT from_node_id,to_node_id,seconds,edge_type FROM station_edges",rs -> {
            graphBuilder.addEdge(rs.getInt(1),rs.getInt(2),rs.getInt(3),"TRANSFER".equals(rs.getString(4)));
        });
        var graph=graphBuilder.build();
        var index=StationIndex.of(graph);
        Map<Integer,StationSearchCenter.Coordinate> coordinates=new HashMap<>();
        jdbc.query("SELECT id,latitude,longitude FROM station_nodes",rs -> {
            coordinates.put(rs.getInt(1),new StationSearchCenter.Coordinate(rs.getBigDecimal(2),rs.getBigDecimal(3)));
        });
        var centers=StationSearchCenter.build(graph,index,coordinates);
        context=new AnnotationConfigApplicationContext();
        context.register(TransactionConfig.class);
        context.registerBean("transactionManager",JpaTransactionManager.class,() -> manager);
        context.registerBean(CuratedPlaceRepository.class,() -> repositories.getRepository(CuratedPlaceRepository.class));
        context.registerBean(StationIndex.class,() -> index);
        context.registerBean(StationSearchCenter.class,() -> centers);
        context.register(CuratedPlaceNearbyService.class);
        context.refresh();
        return context.getBean(CuratedPlaceNearbyService.class);
    }

    private List<Link> legacyLinks() throws Exception {
        try(var input=getClass().getResourceAsStream("/place/station-links-before-v23.tsv")) {
            assertThat(input).isNotNull();
            return new String(input.readAllBytes(),StandardCharsets.UTF_8).lines()
                    .filter(line -> !line.isBlank() && !line.startsWith("#"))
                    .map(line -> line.split("\t"))
                    .map(c -> new Link(Long.parseLong(c[0]),c[1],Integer.parseInt(c[2]))).toList();
        }
    }
    private record Link(long placeId,String station,int distance) {}
    @Configuration @EnableTransactionManagement
    static class TransactionConfig {}
}
