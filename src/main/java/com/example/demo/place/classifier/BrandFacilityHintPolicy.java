package com.example.demo.place.classifier;

import java.util.List;
import java.util.Locale;

/**
 * 공식 브랜드 안내를 근거로 검증값이 없는 장소의 시설 가능성을 추정한다.
 *
 * <p>이 결과는 지점별 확인값이 아니므로 DB의 승인 시설값으로 저장하지 않는다. 장소 추천 응답을
 * 만들 때만 사용하며, 실제 {@code curated_place} 시설값이 있으면 그 값을 우선한다.</p>
 */
public final class BrandFacilityHintPolicy {

    private static final List<BrandRule> RULES = List.of(
            new BrandRule(
                    "할리스",
                    List.of("할리스", "HOLLYS"),
                    List.of("휴게소"),
                    WifiHint.LIKELY_AVAILABLE,
                    "https://www.hollys.co.kr/store/korea/korStore.do"
            ),
            new BrandRule(
                    "폴바셋",
                    List.of("폴바셋", "PAUL BASSETT", "PAULBASSETT"),
                    List.of(),
                    WifiHint.LIKELY_AVAILABLE,
                    "https://www.baristapaulbassett.co.kr/contactus/FaqView.pb?referType=L&seq=315"
            )
    );

    /** 상호를 브랜드 규칙과 대조하고, 일치하지 않거나 예외 매장이면 UNKNOWN을 반환한다. */
    public BrandFacilityHint infer(String placeName) {
        String normalizedName = normalize(placeName);
        if (normalizedName.isBlank()) {
            return BrandFacilityHint.unknown();
        }

        return RULES.stream()
                .filter(rule -> rule.matches(normalizedName))
                .filter(rule -> !rule.isException(normalizedName))
                .findFirst()
                .map(BrandRule::toHint)
                .orElseGet(BrandFacilityHint::unknown);
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    }

    /** API 응답 계층이 사용할 추정 결과다. UNKNOWN일 때 브랜드와 근거 URL은 null이다. */
    public record BrandFacilityHint(
            String matchedBrand,
            WifiHint wifiHint,
            String evidenceReference
    ) {
        private static BrandFacilityHint unknown() {
            return new BrandFacilityHint(null, WifiHint.UNKNOWN, null);
        }
    }

    public enum WifiHint {
        LIKELY_AVAILABLE,
        UNKNOWN
    }

    private record BrandRule(
            String brandName,
            List<String> aliases,
            List<String> exceptionKeywords,
            WifiHint wifiHint,
            String evidenceReference
    ) {
        private boolean matches(String normalizedName) {
            return aliases.stream()
                    .map(BrandFacilityHintPolicy::normalize)
                    .anyMatch(normalizedName::contains);
        }

        private boolean isException(String normalizedName) {
            return exceptionKeywords.stream()
                    .map(BrandFacilityHintPolicy::normalize)
                    .anyMatch(normalizedName::contains);
        }

        private BrandFacilityHint toHint() {
            return new BrandFacilityHint(brandName, wifiHint, evidenceReference);
        }
    }
}
