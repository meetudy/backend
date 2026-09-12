package com.example.demo.place.search;

import com.example.demo.place.client.PublicDataPlaceClient;
import java.text.Normalizer;
import java.util.*;

/** 카카오 비교값은 입력으로만 사용하며, 결과에는 독립적인 공공데이터 후보만 반환한다. */
public final class PublicDataPlaceMatcher {
    private PublicDataPlaceMatcher() {}

    /**
     * 선택한 공공 검색 범위의 모든 페이지를 확보한 경우에만 단일 후보를 확정한다.
     * 이름의 공백/대소문자와 주소의 시도 약칭만 정규화하며, 지점·건물번호는 제거하지 않는다.
     * 비교 입력을 필드·로그·캐시에 보관하지 않는다. 자동 비교는 관리자 승인이 아니다.
     */
    public static Optional<PublicDataPlaceClient.Place> match(
            String selectedName, String selectedRoadAddress,
            List<PublicDataPlaceClient.Place> candidates, boolean complete) {
        String name = compact(selectedName);
        String address = address(selectedRoadAddress);
        if (!complete || name.isEmpty() || address.isEmpty() || candidates == null) return Optional.empty();
        Map<String, PublicDataPlaceClient.Place> matching = new LinkedHashMap<>();
        for (var candidate : candidates) {
            if (candidate == null || candidate.bizesId() == null || candidate.bizesId().isBlank()
                    || candidate.lat() == null || candidate.lon() == null) continue;
            boolean sameName = name.equals(compact(candidate.bizesNm()))
                    || name.equals(compact(candidate.bizesNm()) + compact(candidate.brchNm()));
            if (sameName && address.equals(address(candidate.rdnmAdr()))) {
                var previous = matching.putIfAbsent(candidate.bizesId(), candidate);
                // 같은 업소번호인데 내용이 다르면 원본 충돌이다. 첫 응답을 임의 선택하지 않는다.
                if (previous != null && !previous.equals(candidate)) return Optional.empty();
            }
        }
        return matching.size() == 1 ? Optional.of(matching.values().iterator().next()) : Optional.empty();
    }

    private static String compact(String value) {
        return value == null ? "" : Normalizer.normalize(value, Normalizer.Form.NFC)
                .replaceAll("[\\s\\p{Z}]+", "").toLowerCase(Locale.ROOT);
    }

    private static String address(String value) {
        if (value == null || value.isBlank()) return "";
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFC).strip();
        normalized = normalized.replaceFirst("^서울특별시(?=\\s)", "서울")
                .replaceFirst("^인천광역시(?=\\s)", "인천")
                .replaceFirst("^경기도(?=\\s)", "경기");
        // 주소 토큰 경계를 지워 건물번호 '1 2'와 '12'를 같은 값으로 만들지 않는다.
        return normalized.replaceAll("[\\s\\p{Z}]+", " ").toLowerCase(Locale.ROOT);
    }
}
