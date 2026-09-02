package com.example.demo.place.classifier;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static com.example.demo.place.classifier.PlaceSuitabilityClassifier.Suitability.DEMOTED;
import static com.example.demo.place.classifier.PlaceSuitabilityClassifier.Suitability.EXCLUDED;
import static com.example.demo.place.classifier.PlaceSuitabilityClassifier.Suitability.NORMAL;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Kakao 세부 카테고리 후처리 규칙을 외부 API 없이 검증한다. */
class PlaceSuitabilityClassifierTest {

    private final PlaceSuitabilityClassifier classifier = new PlaceSuitabilityClassifier();

    @Test
    @DisplayName("키즈·만화·보드·동물 카페는 모임 장소 후보에서 제외한다")
    void excludesClearlyUnsuitableThemeCafes() {
        assertEquals(EXCLUDED, classifier.classify(
                "플레이 키즈카페", "음식점 > 카페 > 테마카페 > 키즈카페"));
        assertEquals(EXCLUDED, classifier.classify(
                "놀숲 만화카페", "음식점 > 카페 > 테마카페"));
        assertEquals(EXCLUDED, classifier.classify(
                "보드카페 레드버튼", "음식점 > 카페"));
        assertEquals(EXCLUDED, classifier.classify(
                "고양이정원", "음식점 > 카페 > 테마카페 > 고양이카페"));
    }

    @Test
    @DisplayName("명시적인 테이크아웃·무인카페는 삭제하지 않고 후순위로 둔다")
    void demotesUncertainSeatAvailability() {
        assertEquals(DEMOTED, classifier.classify(
                "테이크아웃 커피", "음식점 > 카페"));
        assertEquals(DEMOTED, classifier.classify(
                "24시무인 카페", "음식점 > 카페 > 무인카페"));
    }

    @Test
    @DisplayName("일반·브랜드·디저트 카페는 정상 후보로 유지한다")
    void keepsOrdinaryAndDessertCafes() {
        assertEquals(NORMAL, classifier.classify(
                "스타벅스 강남역점", "음식점 > 카페 > 커피전문점 > 스타벅스"));
        assertEquals(NORMAL, classifier.classify(
                "디저트39 강남점", "음식점 > 카페 > 테마카페 > 디저트카페"));
    }

    @Test
    @DisplayName("이름이나 카테고리가 없어도 오판하거나 예외를 내지 않는다")
    void handlesMissingText() {
        assertEquals(NORMAL, classifier.classify(null, null));
        assertEquals(EXCLUDED, classifier.classify(null, "음식점 > 카페 > 동물 카페"));
    }
}
