package com.example.demo.place.service;

import com.example.demo.common.exception.BusinessException;
import com.example.demo.common.exception.ErrorCode;
import com.example.demo.place.client.KakaoLocalClient;
import com.example.demo.place.entity.CuratedPlace;
import com.example.demo.place.repository.CuratedPlaceRepository;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 제안할 카페를 실시간 검색한다. 외부 응답은 저장하지 않고 등록 여부만 DB에서 대조한다. */
@Service
public class PlaceSubmissionSearchService {
    private final KakaoLocalClient client;
    private final CuratedPlaceRepository places;
    public PlaceSubmissionSearchService(KakaoLocalClient client, CuratedPlaceRepository places) {
        this.client = client;
        this.places = places;
    }

    // 외부 응답을 기다리는 동안 DB 트랜잭션을 유지하지 않는다.
    public Result search(String query, int page) {
        if (query == null || query.isBlank() || query.strip().length() > 100 || page < 1 || page > 3) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER);
        }
        var keyword = query.strip();
        KakaoLocalClient.CategorySearchResponse response;
        try {
            response = client.searchCafeKeyword(keyword, page);
            if (response == null || response.meta() == null || response.documents() == null
                    || response.documents().stream().anyMatch(p -> p == null || p.id() == null
                    || !p.id().matches("[1-9][0-9]{0,31}") || p.place_name() == null)) {
                throw new IllegalStateException("Invalid search response");
            }
        } catch (RuntimeException error) {
            throw new BusinessException(ErrorCode.PLACE_PROVIDER_UNAVAILABLE);
        }
        List<String> ids = response.documents().stream().map(KakaoLocalClient.KakaoPlace::id).toList();
        // 결과마다 exists 조회하지 않고 한 번에 가져와 N+1 조회를 피한다.
        Map<String, CuratedPlace> registered = ids.isEmpty() ? Map.of() : places.findByKakaoPlaceIdIn(ids)
                .stream().collect(Collectors.toMap(CuratedPlace::getKakaoPlaceId, Function.identity()));
        var candidates = response.documents().stream().map(p -> {
            var existing = registered.get(p.id());
            return new Candidate(p.id(), "https://place.map.kakao.com/" + p.id(), p.place_name(),
                    p.road_address_name(), p.address_name(), existing != null,
                    existing == null ? null : existing.getId());
        }).toList();
        return new Result(keyword, page, page < 3 && !response.meta().is_end(), candidates);
    }

    public record Result(String query, int page, boolean hasNext, List<Candidate> places) {}
    /**
     * 프론트는 name 아래 roadAddress를 표시하고, 비어 있으면 address를 사용해 지점을 구분한다.
     * 이 응답은 표시용이며 엔티티/로그/영속 작업 큐에 복사하지 않는다.
     * 공공데이터와 요청 내 메모리 비교 후 즉시 폐기하는 범위는 허용 안내가 있다.
     * 외부 검색 API 전송·응답 후 보관까지 허용된 것은 아니다. 근거: docs/kakao-public-data-policy-review-2026-09-10.md.
     */
    public record Candidate(String kakaoPlaceId, String kakaoPlaceUrl, String name,
                            String roadAddress, String address, boolean registered, Long curatedPlaceId) {}
}
