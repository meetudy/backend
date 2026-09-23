package com.example.demo.place.service;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.place.classifier.BrandFacilityHintPolicy;
import com.example.demo.place.classifier.PlaceSuitabilityClassifier;
import com.example.demo.place.classifier.PlaceSuitabilityClassifier.Suitability;
import com.example.demo.place.client.KakaoLocalClient.KakaoPlace;
import com.example.demo.place.client.KakaoLocalClient.SearchCircle;
import com.example.demo.place.collector.KakaoPlaceCollector;
import com.example.demo.place.dto.PlaceResponse;
import com.example.demo.place.dto.PlaceResponse.*;
import com.example.demo.place.entity.*;
import com.example.demo.place.search.StationSearchCenter;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClientException;
import java.math.BigDecimal;
import java.util.*;

/** 800m 자체 장소와 실시간 카페를 메모리에서 병합하고 설문 우선순위로 정렬한다. */
@Service
public class PlaceService {
    private final CuratedPlaceStationService curated;
    private final KakaoPlaceCollector collector;
    private final StationSearchCenter centers;
    private final com.example.demo.place.repository.RatingPlaceRepository identities;
    private final PlaceSuitabilityClassifier classifier = new PlaceSuitabilityClassifier();
    private final BrandFacilityHintPolicy hints = new BrandFacilityHintPolicy();

    public PlaceService(CuratedPlaceStationService curated, KakaoPlaceCollector collector,
                        StationSearchCenter centers, com.example.demo.place.repository.RatingPlaceRepository identities) {
        this.curated = curated;
        this.collector = collector;
        this.centers = centers;
        this.identities = identities;
    }

    // 외부 응답을 기다리는 동안 DB 트랜잭션을 유지하지 않는다. 자체 조회는 별도 서비스에서 끝낸다.
    public PlaceResponse find(String station) {
        var own = curated.findNearby(station); // 잘못된 역은 외부 호출 전에 404.
        var center = centers.get(station);
        List<KakaoPlace> live;
        try {
            live = collector.collectByDistance(new SearchCircle(
                    center.longitude().doubleValue(), center.latitude().doubleValue(), 800));
        } catch (WebClientException ex) {
            throw new BusinessException(ErrorCode.PLACE_PROVIDER_UNAVAILABLE);
        }
        return new PlaceResponse(station, 800, merge(own, live, center));
    }

    List<Candidate> merge(List<CuratedPlaceStation> own, List<KakaoPlace> live,
                          StationSearchCenter.Coordinate center) {
        List<Candidate> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        // 외부 대기가 끝난 뒤 연결만 일괄 조회한다. 자체 ID와 공통 ID의 숫자가 같다고 가정하지 않는다.
        var identityIds = identities.findIdentityIdsByKakaoIds(live.stream().map(KakaoPlace::id).distinct().toList());
        for (var link : own) {
            var p = link.getCuratedPlace();
            if (p.getKakaoPlaceId() != null && !p.getKakaoPlaceId().isBlank()) seen.add(p.getKakaoPlaceId());
            result.add(new Candidate(Source.CURATED, p.getId().toString(), p.getKakaoPlaceId(), p.getName(),
                    p.getPlaceType(), p.getLatitude(), p.getLongitude(), p.getRoadAddress(), p.getKakaoPlaceUrl(),
                    link.getStraightLineDistanceMeters(), status(p), p.getPowerLevel(), p.getSeatLevel(),
                    p.getWifiStatus(), p.getReservationStatus(), p.getSizeLevel(), Suitability.NORMAL,
                    p.getWifiStatus() == AvailabilityStatus.UNKNOWN ? hints.infer(p.getName()).wifiHint()
                            : BrandFacilityHintPolicy.WifiHint.UNKNOWN, p.getPlaceIdentity().getId()));
        }
        for (var p : live) {
            if (seen.contains(p.id())) continue; // ID가 같으면 자체 정보 보존. 이름만으로 병합하지 않는다.
            Suitability suitability = classifier.classify(p.place_name(), p.category_name());
            if (suitability == Suitability.EXCLUDED) continue;
            BigDecimal lat, lon;
            try {
                lat = new BigDecimal(p.y()); lon = new BigDecimal(p.x());
                if (lat.abs().compareTo(BigDecimal.valueOf(90)) > 0
                        || lon.abs().compareTo(BigDecimal.valueOf(180)) > 0) throw new NumberFormatException();
            } catch (NumberFormatException | NullPointerException ex) {
                throw new BusinessException(ErrorCode.PLACE_PROVIDER_UNAVAILABLE);
            }
            int distance = CuratedPlaceStationService.distanceMeters(lat.doubleValue(), lon.doubleValue(),
                    center.latitude().doubleValue(), center.longitude().doubleValue());
            if (distance > 800) continue; // 두 출처에 같은 직선거리 공식과 경계를 적용한다.
            seen.add(p.id());
            result.add(new Candidate(Source.KAKAO_LIVE, p.id(), p.id(), p.place_name(), PlaceType.CAFE,
                    lat, lon, p.road_address_name() == null || p.road_address_name().isBlank()
                    ? p.address_name() : p.road_address_name(), p.place_url(), distance,
                    FacilityStatus.UNKNOWN, PowerLevel.UNKNOWN, SeatLevel.UNKNOWN, AvailabilityStatus.UNKNOWN,
                    AvailabilityStatus.UNKNOWN, SizeLevel.UNKNOWN, suitability, hints.infer(p.place_name()).wifiHint(),
                    identityIds.get(p.id())));
        }
        return result.stream().sorted(ORDER).toList();
    }

    /**
     * 설문 순서로 단계별 비교: 좌석/공간 → 콘센트/Wi-Fi → 예약 → 거리.
     * 뒤 단계가 앞 단계의 우선순위를 뒤집지 않는다.
     * 좌석/공간 각각 MANY/LARGE=2, MEDIUM=1, FEW/SMALL/UNKNOWN=0의 확인된 여유 보너스.
     * 0점끼리 같은 시설이라는 뜻은 아니다. 실제 상태는 응답에 보존한다.
     * 콘센트 있음과 Wi-Fi 있음은 각각 1, 예약 가능은 1. 브랜드 추정은 점수에 미사용.
     * 기존 분류 정책에 따라 테이크아웃·무인 DEMOTED는 일반 후보 뒤에 둔다.
     */
    static final Comparator<Candidate> ORDER = Comparator
            .comparingInt((Candidate p) -> p.suitability() == Suitability.DEMOTED ? 1 : 0)
            .thenComparing(Comparator.comparingInt(PlaceService::spaceBonus).reversed())
            .thenComparing(Comparator.comparingInt(PlaceService::facilityBonus).reversed())
            .thenComparing(Comparator.comparingInt((Candidate p) ->
                    p.reservationStatus() == AvailabilityStatus.AVAILABLE ? 1 : 0).reversed())
            .thenComparingInt(Candidate::straightLineDistanceMeters)
            .thenComparing(p -> p.source().name()).thenComparing(Candidate::sourceId);

    private static int spaceBonus(Candidate p) {
        return (p.seatLevel() == SeatLevel.MANY ? 2 : p.seatLevel() == SeatLevel.MEDIUM ? 1 : 0)
                + (p.sizeLevel() == SizeLevel.LARGE ? 2 : p.sizeLevel() == SizeLevel.MEDIUM ? 1 : 0);
    }
    private static int facilityBonus(Candidate p) {
        return (p.powerLevel() == PowerLevel.FEW || p.powerLevel() == PowerLevel.MANY ? 1 : 0)
                + (p.wifiStatus() == AvailabilityStatus.AVAILABLE ? 1 : 0);
    }
    private static FacilityStatus status(CuratedPlace p) {
        int known = (p.getPowerLevel() != PowerLevel.UNKNOWN ? 1 : 0)
                + (p.getSeatLevel() != SeatLevel.UNKNOWN ? 1 : 0)
                + (p.getSizeLevel() != SizeLevel.UNKNOWN ? 1 : 0)
                + (p.getWifiStatus() != AvailabilityStatus.UNKNOWN ? 1 : 0)
                + (p.getReservationStatus() != AvailabilityStatus.UNKNOWN ? 1 : 0);
        return known == 5 ? FacilityStatus.VERIFIED : known == 0 ? FacilityStatus.UNKNOWN : FacilityStatus.PARTIAL;
    }
}
