package com.example.demo.place.classifier;

import java.util.List;

/**
 * Kakao 실시간 카페가 모임 장소 후보로 적합한지 문자열 규칙으로 판정한다.
 *
 * <p>Kakao는 요청에서 CE7(카페)보다 세밀한 제외 조건을 제공하지 않으므로 응답의
 * {@code place_name}과 {@code category_name}을 받은 뒤 후처리한다. 이 클래스는 HTTP나 Spring을
 * 모르고 문자열만 받는다. 그래야 외부 API 없이 규칙을 빠르게 테스트할 수 있고, 나중에 다른 장소
 * 공급자를 붙여도 같은 정책을 재사용할 수 있다.</p>
 *
 * <p>키워드는 의도적으로 보수적이다. 잘못 제외하면 사용자는 그 장소를 다시 볼 방법이 없지만,
 * 후순위로 남기면 화면에서 확인할 수 있기 때문이다.</p>
 */
public final class PlaceSuitabilityClassifier {

    private static final List<String> EXCLUDED_KEYWORDS = List.of(
            "키즈카페",
            "만화카페",
            "보드카페",
            "애견카페",
            "고양이카페",
            "동물카페"
    );

    private static final List<String> DEMOTED_KEYWORDS = List.of(
            "테이크아웃",
            "무인카페"
    );

    public Suitability classify(String placeName, String categoryName) {
        String searchable = normalize(placeName) + normalize(categoryName);

        if (containsAny(searchable, EXCLUDED_KEYWORDS)) {
            return Suitability.EXCLUDED;
        }
        if (containsAny(searchable, DEMOTED_KEYWORDS)) {
            return Suitability.DEMOTED;
        }
        return Suitability.NORMAL;
    }

    private boolean containsAny(String searchable, List<String> keywords) {
        return keywords.stream().anyMatch(searchable::contains);
    }

    /** 공백 차이 때문에 같은 카테고리를 놓치지 않으며, null 응답도 안전하게 처리한다. */
    private String normalize(String value) {
        return value == null ? "" : value.replaceAll("\\s+", "");
    }

    public enum Suitability {
        NORMAL,
        DEMOTED,
        EXCLUDED
    }
}
