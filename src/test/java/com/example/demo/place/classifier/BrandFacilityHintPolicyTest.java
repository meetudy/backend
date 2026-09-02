package com.example.demo.place.classifier;

import org.junit.jupiter.api.Test;

import static com.example.demo.place.classifier.BrandFacilityHintPolicy.WifiHint.LIKELY_AVAILABLE;
import static com.example.demo.place.classifier.BrandFacilityHintPolicy.WifiHint.UNKNOWN;
import static org.assertj.core.api.Assertions.assertThat;

/** 공식 브랜드 규칙의 별칭 매칭과 예외 매장 보수 처리를 검증한다. */
class BrandFacilityHintPolicyTest {

    private final BrandFacilityHintPolicy policy = new BrandFacilityHintPolicy();

    @Test
    void infersWifiForKoreanHollysName() {
        BrandFacilityHintPolicy.BrandFacilityHint hint =
                policy.infer("할리스 구로디지털단지역점");

        assertThat(hint.matchedBrand()).isEqualTo("할리스");
        assertThat(hint.wifiHint()).isEqualTo(LIKELY_AVAILABLE);
        assertThat(hint.evidenceReference()).contains("hollys.co.kr");
    }

    @Test
    void matchesEnglishAliasIgnoringCaseAndWhitespace() {
        BrandFacilityHintPolicy.BrandFacilityHint hint =
                policy.infer("  hollys   강남점  ");

        assertThat(hint.wifiHint()).isEqualTo(LIKELY_AVAILABLE);
    }

    @Test
    void infersWifiForPaulBassettFromOfficialFaq() {
        BrandFacilityHintPolicy.BrandFacilityHint hint =
                policy.infer("폴바셋 NC타워삼성점");

        assertThat(hint.matchedBrand()).isEqualTo("폴바셋");
        assertThat(hint.wifiHint()).isEqualTo(LIKELY_AVAILABLE);
        assertThat(hint.evidenceReference()).contains("baristapaulbassett.co.kr");
    }

    @Test
    void keepsRestAreaBranchUnknownBecauseOfficialSiteExcludesIt() {
        BrandFacilityHintPolicy.BrandFacilityHint hint =
                policy.infer("할리스 매송휴게소점");

        assertThat(hint.matchedBrand()).isNull();
        assertThat(hint.wifiHint()).isEqualTo(UNKNOWN);
        assertThat(hint.evidenceReference()).isNull();
    }

    @Test
    void keepsUnverifiedBrandAndMissingNameUnknown() {
        assertThat(policy.infer("스타벅스 명동길점").wifiHint()).isEqualTo(UNKNOWN);
        assertThat(policy.infer("카페모노블럭").wifiHint()).isEqualTo(UNKNOWN);
        assertThat(policy.infer(null).wifiHint()).isEqualTo(UNKNOWN);
    }
}
