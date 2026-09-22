package com.example.demo.place.service;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.place.dto.PlaceDetailResponse;
import com.example.demo.place.dto.PlaceDetailResponse.Facilities;
import com.example.demo.place.dto.PlaceDetailResponse.Photo;
import com.example.demo.place.entity.*;
import com.example.demo.place.repository.CuratedPlaceRepository;
import com.example.demo.place.repository.PlaceRatingRepository;
import com.example.demo.place.repository.RatingPlaceRepository;
import com.example.demo.place.repository.RatingPlaceRepository.Target;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Objects;

/**
 * 공개 장소의 기본정보·승인 사진/시설·별점을 상세 응답으로 조합한다.
 * 외부 재검색은 DB 트랜잭션 밖에서 실행하고, 조회 과정에서는 식별자를 발급하지 않는다.
 */
@Service
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class PlaceDetailService {
    private final RatingPlaceRepository identities;
    private final CuratedPlaceRepository places;
    private final SubmissionPhotoStore photos;
    private final PlaceRatingRepository ratings;
    private final ExternalPlaceResolver external;
    private final TransactionTemplate read;

    public PlaceDetailService(RatingPlaceRepository identities, CuratedPlaceRepository places,
                              SubmissionPhotoStore photos, PlaceRatingRepository ratings,
                              ExternalPlaceResolver external, PlatformTransactionManager manager) {
        this.identities = identities;
        this.places = places;
        this.photos = photos;
        this.ratings = ratings;
        this.external = external;
        this.read = new TransactionTemplate(manager);
        this.read.setReadOnly(true);
    }

    public PlaceDetailResponse find(Long placeId, String kakaoPlaceId, String stationName) {
        if ((placeId == null) == (kakaoPlaceId == null) || (placeId != null && placeId <= 0)
                || (kakaoPlaceId != null && !kakaoPlaceId.matches("[1-9][0-9]{0,31}"))) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        }
        Lookup before = read.execute(tx -> lookup(placeId, kakaoPlaceId));
        if (before.detail() != null) return before.detail();
        String externalId = before.target() == null ? kakaoPlaceId : before.target().kakaoPlaceId();
        if (externalId == null) throw unavailable();
        var live = external.resolve(stationName, externalId);

        return read.execute(tx -> {
            // 재검색 중 승인·숨김·공통 ID 생성이 발생했을 수 있으므로 최신 DB 상태를 다시 읽는다.
            Lookup current = lookup(placeId, kakaoPlaceId);
            if (current.detail() != null) return current.detail();
            Target target = current.target();
            if (target != null && !Objects.equals(externalId, target.kakaoPlaceId())) throw unavailable();
            var summary = target == null ? new PlaceRatingRepository.Summary(null, 0) : ratings.summarize(target.id());
            return new PlaceDetailResponse(target == null ? null : target.id(), externalId,
                    live.name(), live.address(), live.latitude(), live.longitude(), PlaceType.CAFE,
                    List.of(), null, new Facilities(PowerLevel.UNKNOWN, SeatLevel.UNKNOWN,
                    AvailabilityStatus.UNKNOWN, AvailabilityStatus.UNKNOWN, SizeLevel.UNKNOWN),
                    summary.averageRating(), summary.ratingCount());
        });
    }

    /** JPA 엔티티를 밖으로 반환하지 않고 읽기 트랜잭션 안에서 DTO까지 완성한다. */
    private Lookup lookup(Long placeId, String kakaoPlaceId) {
        Target target = placeId == null ? identities.findByKakaoId(kakaoPlaceId).orElse(null)
                : identities.findById(placeId).orElseThrow(PlaceDetailService::unavailable);
        if (target == null || !target.curated()) return new Lookup(target, null);
        if (!target.active()) throw unavailable();
        var place = places.findByPlaceIdentityId(target.id())
                .filter(p -> p.getVisibilityStatus() == PlaceVisibilityStatus.ACTIVE)
                .orElseThrow(PlaceDetailService::unavailable);
        var summary = ratings.summarize(target.id());
        var images = photos.publicIds(target.id()).stream()
                .map(id -> new Photo(id, "/api/place-photos/" + id)).toList();
        return new Lookup(target, new PlaceDetailResponse(target.id(), target.kakaoPlaceId(),
                place.getName(), place.getRoadAddress(), place.getLatitude(), place.getLongitude(), place.getPlaceType(),
                images, place.getDescription(), new Facilities(place.getPowerLevel(), place.getSeatLevel(),
                place.getWifiStatus(), place.getReservationStatus(), place.getSizeLevel()),
                summary.averageRating(), summary.ratingCount()));
    }

    private static BusinessException unavailable() { return new BusinessException(ErrorCode.PLACE_NOT_AVAILABLE); }
    private record Lookup(Target target, PlaceDetailResponse detail) {}
}
