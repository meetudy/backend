package com.example.demo.place.repository;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.place.entity.PlaceRating;
import com.example.demo.place.entity.PlaceRatingId;
import com.example.demo.place.service.ExternalPlaceResolver;
import com.example.demo.place.service.PlaceRatingService;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 전용 임시 MySQL에서 V21·JPA 매핑·실제 저장소 프록시의 동시 저장과 롤백을 검증한다. */
@Tag("external")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PlaceRatingMysqlIntegrationTest {
    private AnnotationConfigApplicationContext context;
    private LocalContainerEntityManagerFactoryBean factory;
    private JdbcTemplate jdbc;
    private PlaceRatingRepository ratings;
    private TransactionTemplate transactions;
    private PlaceRatingService service;
    private final ExternalPlaceResolver external = mock(ExternalPlaceResolver.class);
    private final String user = "550e8400-e29b-41d4-a716-446655440000";

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement(proxyTargetClass = true)
    static class TransactionConfig {}

    @BeforeAll
    void initialize() throws Exception {
        // 개발/운영 DB 주소를 받지 않는다. 새로 만든 전용 컨테이너만 사용한다.
        var source = new DriverManagerDataSource(
                "jdbc:mysql://127.0.0.1:3310/rating_verify?allowPublicKeyRetrieval=true&useSSL=false",
                "root", "");
        jdbc = new JdbcTemplate(source);
        // 부모 식별자만 최소 준비하고, 별점 테이블은 원본 V21로 생성한다.
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS place_identity (
                    id BIGINT PRIMARY KEY AUTO_INCREMENT,
                    kakao_place_id VARCHAR(32),
                    UNIQUE KEY uk_place_identity_kakao_id (kakao_place_id)
                ) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """);
        try (var connection = source.getConnection()) {
            try (var tables = connection.getMetaData().getTables("rating_verify", null, "place_rating", null)) {
                if (!tables.next()) {
                    ScriptUtils.executeSqlScript(connection,
                            new ClassPathResource("db/migration/V21__add_place_rating.sql"));
                }
            }
        }
        // 공개 상태/동시 승인 확인용 최소 부모 테이블. 전체 장소 스키마 검증은 아니다.
        jdbc.execute("""
                CREATE TABLE IF NOT EXISTS curated_place (
                    place_identity_id BIGINT PRIMARY KEY,
                    visibility_status VARCHAR(20) NOT NULL,
                    FOREIGN KEY (place_identity_id) REFERENCES place_identity(id)
                )
                """);
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(source);
        factory.setManagedTypes(PersistenceManagedTypes.of(
                PlaceRating.class.getName(), PlaceRatingId.class.getName()));
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate"));
        factory.afterPropertiesSet();
        var manager = new JpaTransactionManager(factory.getObject());
        manager.afterPropertiesSet();
        transactions = new TransactionTemplate(manager);
        context = new AnnotationConfigApplicationContext();
        context.register(TransactionConfig.class);
        context.registerBean("transactionManager", JpaTransactionManager.class, () -> manager);
        context.registerBean(JdbcTemplate.class, () -> jdbc);
        context.registerBean(ExternalPlaceResolver.class, () -> external);
        context.register(PlaceRatingRepository.class);
        context.register(RatingPlaceRepository.class, PlaceRatingService.class);
        context.refresh();
        ratings = context.getBean(PlaceRatingRepository.class);
        service = context.getBean(PlaceRatingService.class);
    }

    @BeforeEach
    void resetVerificationRows() {
        jdbc.update("DELETE FROM rating_verify.place_rating");
        jdbc.update("DELETE FROM rating_verify.curated_place");
        jdbc.update("DELETE FROM rating_verify.place_identity");
        jdbc.update("INSERT INTO place_identity(id) VALUES (1), (2)");
        reset(external);
    }

    @AfterAll
    void close() {
        if (context != null) context.close();
        if (factory != null) factory.destroy();
    }

    private PlaceRatingId key(long place) { return new PlaceRatingId(place, user); }

    @Test
    void emptyReadsDoNotCreateRows() {
        assertTrue(ratings.findMyScore(key(1)).isEmpty());
        assertNull(ratings.summarize(1L).averageRating());
        assertEquals(0, ratings.summarize(1L).ratingCount());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM place_rating", Integer.class));
    }

    @Test
    void insertUpdateAndReplayKeepOneRating() {
        ratings.upsert(key(1), 4);
        assertEquals(4, ratings.findMyScore(key(1)).orElseThrow());
        ratings.upsert(key(1), 2);
        ratings.upsert(key(1), 2);
        assertEquals(2, ratings.findMyScore(key(1)).orElseThrow());
        assertEquals(1, ratings.summarize(1L).ratingCount());
        assertEquals(new BigDecimal("2.0"), ratings.summarize(1L).averageRating());
    }

    @Test
    void aggregatesRoundAndSeparatePlacesAndUsers() {
        ratings.upsert(key(1), 4);
        ratings.upsert(new PlaceRatingId(1L, UUID.randomUUID().toString()), 4);
        ratings.upsert(new PlaceRatingId(1L, UUID.randomUUID().toString()), 5);
        ratings.upsert(key(2), 1);
        assertEquals(new BigDecimal("4.3"), ratings.summarize(1L).averageRating());
        assertEquals(3, ratings.summarize(1L).ratingCount());
        assertEquals(1, ratings.findMyScore(key(2)).orElseThrow());
        assertTrue(ratings.findMyScore(new PlaceRatingId(1L, UUID.randomUUID().toString())).isEmpty());
        ratings.upsert(key(1), 5);
        assertEquals(new BigDecimal("4.7"), ratings.summarize(1L).averageRating());
    }

    @Test
    void entityValidationRejectsWriteAndPreservesPreviousScore() {
        ratings.upsert(key(1), 4);
        var error = assertThrows(BusinessException.class, () -> ratings.upsert(key(1), 6));
        assertEquals(ErrorCode.INVALID_PARAMETER, error.getErrorCode());
        assertThrows(BusinessException.class, () -> ratings.upsert(key(2), 0));
        assertEquals(4, ratings.findMyScore(key(1)).orElseThrow());
        assertTrue(ratings.findMyScore(key(2)).isEmpty());
    }

    @Test
    void databaseEnforcesScoreAndForeignKeyEvenWithoutEntity() {
        for (int score : new int[] {0, 6}) {
            var error = assertThrows(DataAccessException.class, () -> jdbc.update(
                    "INSERT INTO place_rating VALUES (1, ?, ?)", user, score));
            // MySQL CHECK 위반은 SQLState HY000으로 전달될 수 있어 원인 코드까지 검사한다.
            var cause = assertInstanceOf(java.sql.SQLException.class, error.getMostSpecificCause());
            assertEquals(3819, cause.getErrorCode());
        }
        assertThrows(DataIntegrityViolationException.class, () -> ratings.upsert(key(999), 4));
        ratings.upsert(key(1), 4);
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "DELETE FROM place_identity WHERE id=1"));
    }

    @Test
    void outerTransactionRollsBackIdentityAndRatingTogether() {
        assertThrows(IllegalStateException.class, () -> transactions.executeWithoutResult(tx -> {
            jdbc.update("INSERT INTO place_identity(id) VALUES (3)");
            ratings.upsert(key(3), 5);
            assertEquals(5, ratings.findMyScore(key(3)).orElseThrow());
            throw new IllegalStateException("simulated failure after rating write");
        }));
        assertTrue(ratings.findMyScore(key(3)).isEmpty());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM place_identity WHERE id=3", Integer.class));
    }

    @Test
    void jpaReadsCompositeKeyAndScoreWrittenByJdbc() {
        ratings.upsert(key(1), 5);
        try (var entityManager = factory.getObject().createEntityManager()) {
            PlaceRating stored = entityManager.find(PlaceRating.class, key(1));
            assertNotNull(stored);
            assertEquals(key(1), stored.getId());
            assertEquals(5, stored.getScore());
        }
    }

    @Test
    void concurrentFirstWritesWithSameKeyAllSucceedAndLeaveOneRow() throws Exception {
        concurrentWrites(true);
        assertEquals(1, ratings.summarize(1L).ratingCount());
        int score = ratings.findMyScore(key(1)).orElseThrow();
        assertTrue(score >= 1 && score <= 5);
        // 동시 요청의 최종 순서를 가정하지 않는다. 이후 명시적 수정은 확정적으로 반영된다.
        ratings.upsert(key(1), 3);
        assertEquals(3, ratings.findMyScore(key(1)).orElseThrow());
    }

    @Test
    void concurrentDifferentUsersDoNotLoseRatings() throws Exception {
        concurrentWrites(false);
        assertEquals(8, ratings.summarize(1L).ratingCount());
        assertEquals(new BigDecimal("2.6"), ratings.summarize(1L).averageRating());
    }

    private void concurrentWrites(boolean sameUser) throws Exception {
        var ready = new CountDownLatch(8);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(8)) {
            var futures = new ArrayList<Future<?>>();
            for (int index = 0; index < 8; index++) {
                int score = index % 5 + 1;
                var id = sameUser ? key(1) : new PlaceRatingId(1L, UUID.randomUUID().toString());
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    if (!start.await(10, TimeUnit.SECONDS)) throw new AssertionError("start timeout");
                    ratings.upsert(id, score);
                    return null;
                }));
            }
            try {
                assertTrue(ready.await(10, TimeUnit.SECONDS));
            } finally {
                start.countDown();
            }
            for (var future : futures) future.get(20, TimeUnit.SECONDS);
        }
    }

    @Test
    void serviceSavesActivePlaceAndNormalizesUuidWithoutExternalCall() {
        jdbc.update("INSERT INTO curated_place VALUES (1, 'ACTIVE')");
        var selection = new PlaceRatingService.Selection(1L, null, null);
        var saved = service.save(user.toUpperCase(java.util.Locale.ROOT), selection, 5);
        assertEquals(1L, saved.placeId());
        assertEquals(5, service.findMine(user, selection).myRating());
        assertEquals(1, service.save(user, selection, 3).ratingCount());
        assertEquals(3, service.findMine(user, selection).myRating());
        verifyNoInteractions(external);
    }

    @Test
    void serviceResolvesOutsideEvenCallerTransactionAndReusesExternalIdentity() {
        when(external.resolve("강남", "123")).thenAnswer(call -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            return null; // 표시 정보는 서비스가 사용하거나 보관하지 않는다.
        });
        var input = new PlaceRatingService.Selection(null, "123", "강남");
        var saved = transactions.execute(tx -> service.save(user, input, 4));
        assertNotNull(saved);
        var byId = new PlaceRatingService.Selection(saved.placeId(), null, "강남");
        assertEquals(saved.placeId(), service.save(user, byId, 2).placeId());
        assertEquals(2, service.findMine(user,
                new PlaceRatingService.Selection(null, "123", null)).myRating());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM place_identity WHERE kakao_place_id='123'", Integer.class));
        verify(external, times(2)).resolve("강남", "123");
    }

    @Test
    void serviceConcurrentFirstRatingsShareOneExternalIdentity() throws Exception {
        var ready = new CountDownLatch(4);
        when(external.resolve("강남", "123")).thenAnswer(call -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            ready.countDown();
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            return null;
        });
        try (var pool = Executors.newFixedThreadPool(4)) {
            var futures = new ArrayList<Future<PlaceRatingService.Saved>>();
            for (int index = 0; index < 4; index++) {
                futures.add(pool.submit(() -> service.save(user,
                        new PlaceRatingService.Selection(null, "123", "강남"), 4)));
            }
            long id = futures.getFirst().get(20, TimeUnit.SECONDS).placeId();
            for (var future : futures) assertEquals(id, future.get(20, TimeUnit.SECONDS).placeId());
            assertEquals(1, ratings.summarize(id).ratingCount());
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM place_identity WHERE kakao_place_id='123'", Integer.class));
        }
    }

    @Test
    void serviceRatingFailureRollsBackNewIdentity() {
        jdbc.execute("""
                CREATE TRIGGER rating_verify_failure BEFORE INSERT ON place_rating
                FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'simulated rating failure'
                """);
        try {
            assertThrows(DataAccessException.class, () -> service.save(user,
                    new PlaceRatingService.Selection(null, "123", "강남"), 4));
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM place_identity WHERE kakao_place_id='123'", Integer.class));
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM place_rating", Integer.class));
        } finally {
            jdbc.execute("DROP TRIGGER rating_verify_failure");
        }
    }

    @Test
    void serviceRejectsHiddenPlaceByEitherIdentifierAndDoesNotExposeMyScore() {
        jdbc.update("UPDATE place_identity SET kakao_place_id='123' WHERE id=1");
        jdbc.update("INSERT INTO curated_place VALUES (1, 'HIDDEN')");
        for (var selection : java.util.List.of(new PlaceRatingService.Selection(1L, null, null),
                new PlaceRatingService.Selection(null, "123", "강남"))) {
            assertBusiness(ErrorCode.PLACE_NOT_AVAILABLE, () -> service.save(user, selection, 4));
            assertBusiness(ErrorCode.PLACE_NOT_AVAILABLE, () -> service.findMine(user, selection));
        }
        verifyNoInteractions(external);
    }

    @Test
    void serviceRechecksVisibilityAfterExternalWait() {
        jdbc.update("UPDATE place_identity SET kakao_place_id='123' WHERE id=1");
        when(external.resolve("강남", "123")).thenAnswer(call -> {
            jdbc.update("INSERT INTO curated_place VALUES (1, 'HIDDEN')");
            return null;
        });
        assertBusiness(ErrorCode.PLACE_NOT_AVAILABLE, () -> service.save(user,
                new PlaceRatingService.Selection(1L, null, "강남"), 4));
        assertTrue(ratings.findMyScore(key(1)).isEmpty());
    }

    @Test
    void serviceReadDoesNotCreateIdentityAndMissingExplicitIdIsUnavailable() {
        assertNull(service.findMine(user, new PlaceRatingService.Selection(null, "123", null)).myRating());
        assertBusiness(ErrorCode.PLACE_NOT_AVAILABLE,
                () -> service.findMine(user, new PlaceRatingService.Selection(999L, null, null)));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM place_identity", Integer.class));
        verifyNoInteractions(external);
    }

    @Test
    void serviceRejectsMalformedInputBeforeLookupOrWrite() {
        var valid = new PlaceRatingService.Selection(1L, null, null);
        for (String bad : new String[] {"", "1-1-1-1-1", "not-a-uuid"}) {
            assertBusiness(ErrorCode.INVALID_PARAMETER, () -> service.save(bad, valid, 4));
        }
        for (var selection : java.util.List.of(new PlaceRatingService.Selection(null, null, null),
                new PlaceRatingService.Selection(1L, "123", null),
                new PlaceRatingService.Selection(-1L, null, null),
                new PlaceRatingService.Selection(null, "invalid", null))) {
            assertBusiness(ErrorCode.INVALID_PARAMETER, () -> service.save(user, selection, 4));
        }
        assertBusiness(ErrorCode.INVALID_PARAMETER, () -> service.save(user, valid, null));
        assertBusiness(ErrorCode.INVALID_PARAMETER, () -> service.save(user, valid, 6));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM place_rating", Integer.class));
        verifyNoInteractions(external);
    }

    @Test
    void serviceExternalFailureDoesNotIssueIdentity() {
        when(external.resolve("강남", "123")).thenThrow(new BusinessException(ErrorCode.PLACE_PROVIDER_UNAVAILABLE));
        assertBusiness(ErrorCode.PLACE_PROVIDER_UNAVAILABLE, () -> service.save(user,
                new PlaceRatingService.Selection(null, "123", "강남"), 4));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM place_identity", Integer.class));
    }

    private void assertBusiness(ErrorCode code, Runnable operation) {
        assertEquals(code, assertThrows(BusinessException.class, operation::run).getErrorCode());
    }
}
