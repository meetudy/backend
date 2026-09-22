package com.example.demo.place.service;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.place.entity.PlaceRatingId;
import com.example.demo.place.repository.PlaceRatingRepository;
import com.example.demo.place.repository.RatingPlaceRepository;
import com.example.demo.place.repository.RatingPlaceRepository.Target;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/**
 * 외부 장소 확인 뒤 공통 ID 발급·별점 저장·집계를 하나의 트랜잭션으로 처리한다.
 * 호출자가 트랜잭션을 열었어도 외부 조회 중에는 중단하고 DB 처리 구간에서만 새로 시작한다.
 */
@Service
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class PlaceRatingService {
    private final RatingPlaceRepository places;
    private final PlaceRatingRepository ratings;
    private final ExternalPlaceResolver external;
    private final TransactionTemplate write;
    private final TransactionTemplate read;

    public PlaceRatingService(RatingPlaceRepository places, PlaceRatingRepository ratings,
                              ExternalPlaceResolver external, PlatformTransactionManager manager) {
        this.places = places;
        this.ratings = ratings;
        this.external = external;
        this.write = new TransactionTemplate(manager);
        this.read = new TransactionTemplate(manager);
        this.read.setReadOnly(true);
    }

    public Saved save(String anonymousId, Selection selection, Integer score) {
        String user = validatedUser(anonymousId);
        validateSelection(selection);
        if (score == null || score < 1 || score > 5) throw invalid();
        Target before = find(selection);
        requireVisible(before);
        String verifiedKakaoId;
        if (before == null || !before.curated()) {
            verifiedKakaoId = before == null ? selection.kakaoPlaceId() : before.kakaoPlaceId();
            if (verifiedKakaoId == null) throw unavailable();
            // 검색 결과의 표시 정보는 보관하지 않고 이번 요청에서 확인한 ID만 사용한다.
            external.resolve(selection.stationName(), verifiedKakaoId);
        } else {
            verifiedKakaoId = null;
        }
        return write.execute(tx -> {
            long id = before == null ? places.getOrCreate(verifiedKakaoId) : before.id();
            Target current = places.lockById(id).orElseThrow(PlaceRatingService::unavailable);
            requireVisible(current);
            if (!current.curated() && (verifiedKakaoId == null
                    || !Objects.equals(verifiedKakaoId, current.kakaoPlaceId()))) throw unavailable();
            ratings.upsert(new PlaceRatingId(id, user), score);
            var summary = ratings.summarize(id);
            return new Saved(id, score, summary.averageRating(), summary.ratingCount());
        });
    }

    /** 외부 검색이나 ID 발급 없이 저장된 내 점수만 읽는다. */
    public MyRating findMine(String anonymousId, Selection selection) {
        String user = validatedUser(anonymousId);
        validateSelection(selection);
        return read.execute(tx -> {
            Target target = find(selection);
            requireVisible(target);
            return new MyRating(target == null ? null : ratings.findMyScore(
                    new PlaceRatingId(target.id(), user)).orElse(null));
        });
    }

    private Target find(Selection selection) {
        if (selection.placeId() != null) {
            return places.findById(selection.placeId()).orElseThrow(PlaceRatingService::unavailable);
        }
        return places.findByKakaoId(selection.kakaoPlaceId()).orElse(null);
    }

    private static void requireVisible(Target target) {
        if (target != null && target.curated() && !target.active()) throw unavailable();
    }

    private static void validateSelection(Selection value) {
        if (value == null || (value.placeId() == null) == (value.kakaoPlaceId() == null)
                || (value.placeId() != null && value.placeId() <= 0)
                || (value.kakaoPlaceId() != null && !value.kakaoPlaceId().matches("[1-9][0-9]{0,31}"))) {
            throw invalid();
        }
    }

    private static String validatedUser(String value) {
        if (value == null || !value.matches(
                "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")) {
            throw invalid();
        }
        return UUID.fromString(value).toString();
    }

    private static BusinessException invalid() { return new BusinessException(ErrorCode.INVALID_PARAMETER); }
    private static BusinessException unavailable() { return new BusinessException(ErrorCode.PLACE_NOT_AVAILABLE); }

    /** 외부 전용 대상의 저장에만 stationName이 필요하며 내 점수 조회에는 필요 없다. */
    public record Selection(Long placeId, String kakaoPlaceId, String stationName) {}
    public record Saved(long placeId, int myRating, BigDecimal averageRating, long ratingCount) {}
    public record MyRating(Integer myRating) {}
}
